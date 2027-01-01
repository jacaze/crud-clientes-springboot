package com.example.crud_banco_springboot.service;

import com.example.crud_banco_springboot.dto.TransacaoValorDTO;
import com.example.crud_banco_springboot.dto.TransferenciaRequestDTO;
import com.example.crud_banco_springboot.exception.SaldoInsuficienteException;
import com.example.crud_banco_springboot.model.ContaBancaria;
import com.example.crud_banco_springboot.model.TipoConta;
import com.example.crud_banco_springboot.repository.ContaBancariaRepository;
import com.example.crud_banco_springboot.repository.TransacaoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testes reais de concorrência multi-thread contra banco relacional em memória (H2).
 * Valida prevenção de double-spending, lost updates e deadlocks (SEC-05).
 */
@SpringBootTest
class TransacaoConcurrencyIntegrationTest {

    @Autowired
    private TransacaoService transacaoService;

    @Autowired
    private ContaBancariaRepository contaBancariaRepository;

    @Autowired
    private TransacaoRepository transacaoRepository;

    @BeforeEach
    void limparBanco() {
        transacaoRepository.deleteAll();
        contaBancariaRepository.deleteAll();
    }

    private ContaBancaria criarConta(String numeroConta, BigDecimal saldoInicial) {
        ContaBancaria conta = new ContaBancaria();
        conta.setAgencia("0001");
        conta.setNumeroConta(numeroConta);
        conta.setSaldo(saldoInicial);
        conta.setTipoConta(TipoConta.CORRENTE);
        return contaBancariaRepository.save(conta);
    }

    @Test
    @DisplayName("Deve impedir double-spending quando 20 threads tentam sacar simultaneamente da mesma conta")
    void deveImpedirDoubleSpendingEmSaquesConcorrentes() throws InterruptedException {
        // Saldo inicial: R$ 100,00. Cada thread tenta sacar R$ 20,00 (apenas 5 podem ter sucesso).
        ContaBancaria conta = criarConta("10001", new BigDecimal("100.00"));
        int totalThreads = 20;

        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch readyLatch = new CountDownLatch(totalThreads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalThreads);

        AtomicInteger sucessos = new AtomicInteger();
        AtomicInteger saldoInsuficiente = new AtomicInteger();
        List<Throwable> errosInesperados = new CopyOnWriteArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    transacaoService.sacar(conta.getId(), new TransacaoValorDTO(new BigDecimal("20.00")));
                    sucessos.incrementAndGet();
                } catch (SaldoInsuficienteException e) {
                    saldoInsuficiente.incrementAndGet();
                } catch (Throwable t) {
                    errosInesperados.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertTrue(readyLatch.await(10, TimeUnit.SECONDS));
        startLatch.countDown(); // Dispara todas as 20 threads ao mesmo tempo
        assertTrue(doneLatch.await(30, TimeUnit.SECONDS));
        executor.shutdownNow();

        ContaBancaria contaFinal = contaBancariaRepository.findById(conta.getId()).orElseThrow();

        assertTrue(errosInesperados.isEmpty(), "Erros inesperados: " + errosInesperados);
        assertEquals(5, sucessos.get(), "Apenas 5 saques de R$ 20 deveriam ser autorizados");
        assertEquals(15, saldoInsuficiente.get(), "Os outros 15 saques deveriam falhar por saldo insuficiente");
        assertEquals(0, BigDecimal.ZERO.compareTo(contaFinal.getSaldo()), "Saldo final deve ser exatamente R$ 0.00");
        assertEquals(5, transacaoRepository.findByContaId(conta.getId()).size());
    }

    @Test
    @DisplayName("Deve preservar todos os depósitos concorrentes sem perda de atualização (lost update)")
    void devePreservarDepositosConcorrentesSemLostUpdate() throws InterruptedException {
        ContaBancaria conta = criarConta("20002", BigDecimal.ZERO);
        int totalThreads = 30;

        ExecutorService executor = Executors.newFixedThreadPool(10);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalThreads);
        List<Throwable> erros = new CopyOnWriteArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    transacaoService.depositar(conta.getId(), new TransacaoValorDTO(new BigDecimal("10.00")));
                } catch (Throwable t) {
                    erros.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(30, TimeUnit.SECONDS));
        executor.shutdownNow();

        ContaBancaria contaFinal = contaBancariaRepository.findById(conta.getId()).orElseThrow();

        assertTrue(erros.isEmpty(), "Erros inesperados: " + erros);
        assertEquals(0, new BigDecimal("300.00").compareTo(contaFinal.getSaldo()),
                "Saldo final deve refletir todos os 30 depósitos de R$ 10.00");
        assertEquals(30, transacaoRepository.findByContaId(conta.getId()).size());
    }

    @Test
    @DisplayName("Deve concluir transferências bidirecionais simultâneas (A->B e B->A) sem deadlock e conservando o saldo total")
    void devePrevenirDeadlockEmTransferenciasBidirecionaisSimultaneas() throws InterruptedException {
        ContaBancaria contaA = criarConta("30001", new BigDecimal("1000.00"));
        ContaBancaria contaB = criarConta("30002", new BigDecimal("1000.00"));

        int operacoesPorDirecao = 15;
        int totalOperacoes = operacoesPorDirecao * 2;

        ExecutorService executor = Executors.newFixedThreadPool(12);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalOperacoes);
        List<Throwable> erros = new CopyOnWriteArrayList<>();
        List<Runnable> tarefas = new ArrayList<>();

        for (int i = 0; i < operacoesPorDirecao; i++) {
            // A -> B
            tarefas.add(() -> {
                try {
                    startLatch.await();
                    transacaoService.transferir(new TransferenciaRequestDTO(
                            contaA.getId(), contaB.getId(), new BigDecimal("10.00")));
                } catch (Throwable t) {
                    erros.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
            // B -> A
            tarefas.add(() -> {
                try {
                    startLatch.await();
                    transacaoService.transferir(new TransferenciaRequestDTO(
                            contaB.getId(), contaA.getId(), new BigDecimal("10.00")));
                } catch (Throwable t) {
                    erros.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        tarefas.forEach(executor::submit);
        startLatch.countDown();
        assertTrue(doneLatch.await(30, TimeUnit.SECONDS), "Timeout: possível deadlock detectado!");
        executor.shutdownNow();

        ContaBancaria finalA = contaBancariaRepository.findById(contaA.getId()).orElseThrow();
        ContaBancaria finalB = contaBancariaRepository.findById(contaB.getId()).orElseThrow();

        assertTrue(erros.isEmpty(), "Erros inesperados durante transferências bidirecionais: " + erros);
        assertEquals(0, new BigDecimal("1000.00").compareTo(finalA.getSaldo()), "Saldo final da conta A deve ser R$ 1000.00");
        assertEquals(0, new BigDecimal("1000.00").compareTo(finalB.getSaldo()), "Saldo final da conta B deve ser R$ 1000.00");
        assertEquals(0, new BigDecimal("2000.00").compareTo(finalA.getSaldo().add(finalB.getSaldo())),
                "A soma total de dinheiro no sistema deve permanecer conservada");
    }
}
