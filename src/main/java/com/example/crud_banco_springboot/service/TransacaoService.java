package com.example.crud_banco_springboot.service;

import com.example.crud_banco_springboot.dto.TransacaoValorDTO;
import com.example.crud_banco_springboot.dto.TransferenciaRequestDTO;
import com.example.crud_banco_springboot.exception.OperacaoInvalidaException;
import com.example.crud_banco_springboot.exception.RecursoNaoEncontradoException;
import com.example.crud_banco_springboot.exception.SaldoInsuficienteException;
import com.example.crud_banco_springboot.model.ContaBancaria;
import com.example.crud_banco_springboot.model.TipoTransacao;
import com.example.crud_banco_springboot.model.Transacao;
import com.example.crud_banco_springboot.repository.ContaBancariaRepository;
import com.example.crud_banco_springboot.repository.TransacaoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Camada de serviço responsável pelas regras de negócio e controle transacional/concorrência
 * das operações financeiras (depósito, saque, transferência e extrato).
 */
@Service
public class TransacaoService {

    private final ContaBancariaRepository contaBancariaRepository;
    private final TransacaoRepository transacaoRepository;

    public TransacaoService(ContaBancariaRepository contaBancariaRepository,
                            TransacaoRepository transacaoRepository) {
        this.contaBancariaRepository = contaBancariaRepository;
        this.transacaoRepository = transacaoRepository;
    }

    @Transactional(readOnly = true)
    public List<Transacao> listarTodas() {
        return transacaoRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Transacao> listarExtratoPorConta(Long contaId) {
        if (!contaBancariaRepository.existsById(contaId)) {
            throw new RecursoNaoEncontradoException("Conta não encontrada");
        }
        return transacaoRepository.findByContaId(contaId);
    }

    @Transactional
    public ContaBancaria depositar(Long contaId, TransacaoValorDTO dto) {
        if (dto == null || dto.valor() == null || dto.valor().compareTo(BigDecimal.ZERO) <= 0) {
            throw new OperacaoInvalidaException("O valor do depósito deve ser maior que zero");
        }

        BigDecimal valor = dto.valor();

        ContaBancaria conta = contaBancariaRepository.findByIdWithLock(contaId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Conta não encontrada"));

        BigDecimal saldoAtual = conta.getSaldo() != null ? conta.getSaldo() : BigDecimal.ZERO;
        conta.setSaldo(saldoAtual.add(valor));

        contaBancariaRepository.save(conta);

        Transacao transacao = new Transacao();
        transacao.setTipoTransacao(TipoTransacao.DEPOSITO);
        transacao.setValor(valor);
        transacao.setDataHora(LocalDateTime.now());
        transacao.setConta(conta);
        transacaoRepository.save(transacao);

        return conta;
    }

    @Transactional
    public ContaBancaria sacar(Long contaId, TransacaoValorDTO dto) {
        if (dto == null || dto.valor() == null || dto.valor().compareTo(BigDecimal.ZERO) <= 0) {
            throw new OperacaoInvalidaException("O valor do saque deve ser maior que zero");
        }

        BigDecimal valor = dto.valor();

        ContaBancaria conta = contaBancariaRepository.findByIdWithLock(contaId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Conta não encontrada"));

        BigDecimal saldoDisponivel = conta.getSaldo() != null ? conta.getSaldo() : BigDecimal.ZERO;

        if (valor.compareTo(saldoDisponivel) > 0) {
            throw new SaldoInsuficienteException("O valor de saque é maior que o saldo em conta");
        }

        conta.setSaldo(saldoDisponivel.subtract(valor));
        contaBancariaRepository.save(conta);

        Transacao transacao = new Transacao();
        transacao.setTipoTransacao(TipoTransacao.SAQUE);
        transacao.setValor(valor);
        transacao.setDataHora(LocalDateTime.now());
        transacao.setConta(conta);
        transacaoRepository.save(transacao);

        return conta;
    }

    @Transactional
    public void transferir(TransferenciaRequestDTO dto) {
        if (dto == null || dto.contaOrigemId() == null || dto.contaDestinoId() == null) {
            throw new OperacaoInvalidaException("As contas de origem e destino são obrigatórias");
        }

        if (dto.valor() == null || dto.valor().compareTo(BigDecimal.ZERO) <= 0) {
            throw new OperacaoInvalidaException("O valor da transferência deve ser maior que zero");
        }

        Long contaOrigemId = dto.contaOrigemId();
        Long contaDestinoId = dto.contaDestinoId();
        BigDecimal valor = dto.valor();

        if (contaOrigemId.equals(contaDestinoId)) {
            throw new OperacaoInvalidaException("A conta de origem não pode ser a mesma que a de destino");
        }

        // Adquire os locks pessimistas sempre em ordem crescente de ID para prevenir deadlocks
        // em transferências bidirecionais simultâneas (ex: A -> B e B -> A ao mesmo tempo).
        Long primeiroId = Math.min(contaOrigemId, contaDestinoId);
        Long segundoId = Math.max(contaOrigemId, contaDestinoId);

        Optional<ContaBancaria> primeiraConta = contaBancariaRepository.findByIdWithLock(primeiroId);
        Optional<ContaBancaria> segundaConta = contaBancariaRepository.findByIdWithLock(segundoId);

        ContaBancaria contaOrigem = (contaOrigemId.equals(primeiroId) ? primeiraConta : segundaConta)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Conta de origem não foi encontrada"));

        ContaBancaria contaDestino = (contaDestinoId.equals(primeiroId) ? primeiraConta : segundaConta)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Conta de destino não foi encontrada"));

        BigDecimal saldoOrigem = contaOrigem.getSaldo() != null ? contaOrigem.getSaldo() : BigDecimal.ZERO;
        BigDecimal saldoDestino = contaDestino.getSaldo() != null ? contaDestino.getSaldo() : BigDecimal.ZERO;

        if (valor.compareTo(saldoOrigem) > 0) {
            throw new SaldoInsuficienteException("Saldo insuficiente na conta de origem");
        }

        contaOrigem.setSaldo(saldoOrigem.subtract(valor));
        contaDestino.setSaldo(saldoDestino.add(valor));

        contaBancariaRepository.save(contaOrigem);
        contaBancariaRepository.save(contaDestino);

        LocalDateTime agora = LocalDateTime.now();

        Transacao transacaoOrigem = new Transacao();
        transacaoOrigem.setTipoTransacao(TipoTransacao.TRANSFERENCIA_ENVIADA);
        transacaoOrigem.setValor(valor);
        transacaoOrigem.setDataHora(agora);
        transacaoOrigem.setConta(contaOrigem);
        transacaoOrigem.setContaRelacionada(contaDestino);
        transacaoRepository.save(transacaoOrigem);

        Transacao transacaoDestino = new Transacao();
        transacaoDestino.setTipoTransacao(TipoTransacao.TRANSFERENCIA_RECEBIDA);
        transacaoDestino.setValor(valor);
        transacaoDestino.setDataHora(agora);
        transacaoDestino.setConta(contaDestino);
        transacaoDestino.setContaRelacionada(contaOrigem);
        transacaoRepository.save(transacaoDestino);
    }
}
