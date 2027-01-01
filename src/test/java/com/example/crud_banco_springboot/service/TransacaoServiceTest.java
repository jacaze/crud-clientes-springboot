package com.example.crud_banco_springboot.service;

import com.example.crud_banco_springboot.dto.TransacaoValorDTO;
import com.example.crud_banco_springboot.dto.TransferenciaRequestDTO;
import com.example.crud_banco_springboot.exception.OperacaoInvalidaException;
import com.example.crud_banco_springboot.exception.RecursoNaoEncontradoException;
import com.example.crud_banco_springboot.exception.SaldoInsuficienteException;
import com.example.crud_banco_springboot.model.ContaBancaria;
import com.example.crud_banco_springboot.model.Transacao;
import com.example.crud_banco_springboot.repository.ContaBancariaRepository;
import com.example.crud_banco_springboot.repository.TransacaoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransacaoServiceTest {

    @Mock
    private ContaBancariaRepository contaBancariaRepository;

    @Mock
    private TransacaoRepository transacaoRepository;

    @InjectMocks
    private TransacaoService transacaoService;

    @Test
    @DisplayName("Deve depositar adquirindo lock pessimista e atualizar saldo corretamente")
    void deveDepositarComLockPessimista() {
        Long contaId = 1L;
        ContaBancaria conta = new ContaBancaria();
        conta.setId(contaId);
        conta.setSaldo(new BigDecimal("100.00"));

        when(contaBancariaRepository.findByIdWithLock(contaId)).thenReturn(Optional.of(conta));

        ContaBancaria atualizada = transacaoService.depositar(contaId, new TransacaoValorDTO(new BigDecimal("50.00")));

        assertEquals(new BigDecimal("150.00"), atualizada.getSaldo());
        verify(contaBancariaRepository).findByIdWithLock(contaId);
        verify(contaBancariaRepository).save(conta);
        verify(transacaoRepository).save(any(Transacao.class));
    }

    @Test
    @DisplayName("Deve bloquear depósito com valor negativo, zero ou nulo sem consultar banco")
    void deveBloquearDepositoInvalido() {
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.depositar(1L, new TransacaoValorDTO(new BigDecimal("-10.00"))));
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.depositar(1L, new TransacaoValorDTO(BigDecimal.ZERO)));
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.depositar(1L, new TransacaoValorDTO(null)));

        verify(contaBancariaRepository, never()).findByIdWithLock(any());
        verify(contaBancariaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve lançar RecursoNaoEncontradoException ao depositar em conta inexistente")
    void deveLancarErroAoDepositarContaInexistente() {
        when(contaBancariaRepository.findByIdWithLock(99L)).thenReturn(Optional.empty());

        assertThrows(RecursoNaoEncontradoException.class,
                () -> transacaoService.depositar(99L, new TransacaoValorDTO(new BigDecimal("25.00"))));

        verify(contaBancariaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve sacar com sucesso adquirindo lock pessimista")
    void deveSacarComLockPessimista() {
        Long contaId = 1L;
        ContaBancaria conta = new ContaBancaria();
        conta.setId(contaId);
        conta.setSaldo(new BigDecimal("100.00"));

        when(contaBancariaRepository.findByIdWithLock(contaId)).thenReturn(Optional.of(conta));

        ContaBancaria atualizada = transacaoService.sacar(contaId, new TransacaoValorDTO(new BigDecimal("40.00")));

        assertEquals(new BigDecimal("60.00"), atualizada.getSaldo());
        verify(contaBancariaRepository).findByIdWithLock(contaId);
        verify(contaBancariaRepository).save(conta);
        verify(transacaoRepository).save(any(Transacao.class));
    }

    @Test
    @DisplayName("Deve recusar saque quando saldo for insuficiente")
    void deveRecusarSaqueComSaldoInsuficiente() {
        ContaBancaria conta = new ContaBancaria();
        conta.setId(1L);
        conta.setSaldo(new BigDecimal("20.00"));

        when(contaBancariaRepository.findByIdWithLock(1L)).thenReturn(Optional.of(conta));

        assertThrows(SaldoInsuficienteException.class,
                () -> transacaoService.sacar(1L, new TransacaoValorDTO(new BigDecimal("50.00"))));

        assertEquals(new BigDecimal("20.00"), conta.getSaldo());
        verify(contaBancariaRepository, never()).save(any());
        verify(transacaoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve bloquear saque com valor negativo ou zero")
    void deveBloquearSaqueInvalido() {
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.sacar(1L, new TransacaoValorDTO(new BigDecimal("-100.00"))));
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.sacar(1L, new TransacaoValorDTO(BigDecimal.ZERO)));

        verify(contaBancariaRepository, never()).findByIdWithLock(any());
    }

    @Test
    @DisplayName("Deve adquirir locks em ordem crescente de ID na transferência para prevenir deadlocks")
    void deveAdquirirLocksEmOrdemCrescenteNaTransferencia() {
        Long idOrigemMaior = 5L;
        Long idDestinoMenor = 2L;

        ContaBancaria contaOrigem = new ContaBancaria();
        contaOrigem.setId(idOrigemMaior);
        contaOrigem.setSaldo(new BigDecimal("300.00"));

        ContaBancaria contaDestino = new ContaBancaria();
        contaDestino.setId(idDestinoMenor);
        contaDestino.setSaldo(new BigDecimal("50.00"));

        when(contaBancariaRepository.findByIdWithLock(idDestinoMenor)).thenReturn(Optional.of(contaDestino));
        when(contaBancariaRepository.findByIdWithLock(idOrigemMaior)).thenReturn(Optional.of(contaOrigem));

        transacaoService.transferir(new TransferenciaRequestDTO(idOrigemMaior, idDestinoMenor, new BigDecimal("100.00")));

        // Garante que o lock da conta ID 2 foi adquirido ANTES da conta ID 5
        InOrder inOrder = inOrder(contaBancariaRepository);
        inOrder.verify(contaBancariaRepository).findByIdWithLock(idDestinoMenor);
        inOrder.verify(contaBancariaRepository).findByIdWithLock(idOrigemMaior);

        assertEquals(new BigDecimal("200.00"), contaOrigem.getSaldo());
        assertEquals(new BigDecimal("150.00"), contaDestino.getSaldo());
        verify(transacaoRepository, times(2)).save(any(Transacao.class));
    }

    @Test
    @DisplayName("Deve recusar transferência para a mesma conta ou com valor inválido")
    void deveRecusarTransferenciaInvalida() {
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.transferir(new TransferenciaRequestDTO(1L, 1L, new BigDecimal("10.00"))));
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.transferir(new TransferenciaRequestDTO(1L, 2L, new BigDecimal("-10.00"))));
        assertThrows(OperacaoInvalidaException.class,
                () -> transacaoService.transferir(new TransferenciaRequestDTO(null, 2L, new BigDecimal("10.00"))));

        verify(contaBancariaRepository, never()).findByIdWithLock(any());
    }

    @Test
    @DisplayName("Deve recusar transferência quando conta de origem ou destino não existir")
    void deveRecusarTransferenciaQuandoContaNaoExistir() {
        ContaBancaria contaExistente = new ContaBancaria();
        contaExistente.setId(1L);
        contaExistente.setSaldo(new BigDecimal("100.00"));

        when(contaBancariaRepository.findByIdWithLock(1L)).thenReturn(Optional.of(contaExistente));
        when(contaBancariaRepository.findByIdWithLock(99L)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException exDestino = assertThrows(RecursoNaoEncontradoException.class,
                () -> transacaoService.transferir(new TransferenciaRequestDTO(1L, 99L, new BigDecimal("10.00"))));
        assertEquals("Conta de destino não foi encontrada", exDestino.getMessage());

        RecursoNaoEncontradoException exOrigem = assertThrows(RecursoNaoEncontradoException.class,
                () -> transacaoService.transferir(new TransferenciaRequestDTO(99L, 1L, new BigDecimal("10.00"))));
        assertEquals("Conta de origem não foi encontrada", exOrigem.getMessage());
    }

    @Test
    @DisplayName("Deve recusar transferência com saldo insuficiente na conta de origem")
    void deveRecusarTransferenciaSaldoInsuficiente() {
        ContaBancaria contaOrigem = new ContaBancaria();
        contaOrigem.setId(1L);
        contaOrigem.setSaldo(new BigDecimal("20.00"));

        ContaBancaria contaDestino = new ContaBancaria();
        contaDestino.setId(2L);
        contaDestino.setSaldo(new BigDecimal("40.00"));

        when(contaBancariaRepository.findByIdWithLock(1L)).thenReturn(Optional.of(contaOrigem));
        when(contaBancariaRepository.findByIdWithLock(2L)).thenReturn(Optional.of(contaDestino));

        assertThrows(SaldoInsuficienteException.class,
                () -> transacaoService.transferir(new TransferenciaRequestDTO(1L, 2L, new BigDecimal("100.00"))));

        assertEquals(new BigDecimal("20.00"), contaOrigem.getSaldo());
        assertEquals(new BigDecimal("40.00"), contaDestino.getSaldo());
        verify(contaBancariaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve retornar extrato quando conta existir e lançar 404 quando não existir")
    void deveListarExtratoOuLancarErro() {
        when(contaBancariaRepository.existsById(1L)).thenReturn(true);
        when(transacaoRepository.findByContaId(1L)).thenReturn(List.of(new Transacao()));

        List<Transacao> extrato = transacaoService.listarExtratoPorConta(1L);
        assertEquals(1, extrato.size());

        when(contaBancariaRepository.existsById(99L)).thenReturn(false);
        assertThrows(RecursoNaoEncontradoException.class, () -> transacaoService.listarExtratoPorConta(99L));
    }
}
