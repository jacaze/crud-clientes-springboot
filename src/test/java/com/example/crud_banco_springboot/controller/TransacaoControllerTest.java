package com.example.crud_banco_springboot.controller;

import com.example.crud_banco_springboot.dto.TransacaoValorDTO;
import com.example.crud_banco_springboot.dto.TransferenciaRequestDTO;
import com.example.crud_banco_springboot.exception.OperacaoInvalidaException;
import com.example.crud_banco_springboot.exception.RecursoNaoEncontradoException;
import com.example.crud_banco_springboot.exception.SaldoInsuficienteException;
import com.example.crud_banco_springboot.model.ContaBancaria;
import com.example.crud_banco_springboot.model.Transacao;
import com.example.crud_banco_springboot.service.TransacaoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TransacaoControllerTest {

    @Mock
    private TransacaoService transacaoService;

    @InjectMocks
    private TransacaoController transacaoController;

    @Test
    @DisplayName("Deve realizar o deposito com sucesso delegando para o TransacaoService")
    void deveDepositarComSucesso() {
        Long contaId = 1L;
        TransacaoValorDTO dto = new TransacaoValorDTO(new BigDecimal("50.00"));

        ContaBancaria contaAtualizada = new ContaBancaria();
        contaAtualizada.setId(contaId);
        contaAtualizada.setSaldo(new BigDecimal("150.00"));

        when(transacaoService.depositar(contaId, dto)).thenReturn(contaAtualizada);

        ResponseEntity<ContaBancaria> resposta = transacaoController.depositar(contaId, dto);

        assertEquals(200, resposta.getStatusCode().value());
        assertNotNull(resposta.getBody());
        assertEquals(new BigDecimal("150.00"), resposta.getBody().getSaldo());
        verify(transacaoService, times(1)).depositar(contaId, dto);
    }

    @Test
    @DisplayName("Deve propagar RecursoNaoEncontradoException ao depositar em conta inexistente")
    void devePropagarErroQuandoContaNaoExistirNoDeposito() {
        Long contaId = 99L;
        TransacaoValorDTO dto = new TransacaoValorDTO(new BigDecimal("50.00"));

        when(transacaoService.depositar(contaId, dto))
                .thenThrow(new RecursoNaoEncontradoException("Conta não encontrada"));

        RecursoNaoEncontradoException ex = assertThrows(
                RecursoNaoEncontradoException.class,
                () -> transacaoController.depositar(contaId, dto)
        );

        assertEquals("Conta não encontrada", ex.getMessage());
    }

    @Test
    @DisplayName("Deve realizar saque com sucesso delegando para o TransacaoService")
    void deveSacarComSucesso() {
        Long contaId = 1L;
        TransacaoValorDTO dto = new TransacaoValorDTO(new BigDecimal("40.00"));

        ContaBancaria contaAtualizada = new ContaBancaria();
        contaAtualizada.setId(contaId);
        contaAtualizada.setSaldo(new BigDecimal("60.00"));

        when(transacaoService.sacar(contaId, dto)).thenReturn(contaAtualizada);

        ResponseEntity<ContaBancaria> resposta = transacaoController.saque(contaId, dto);

        assertEquals(200, resposta.getStatusCode().value());
        assertNotNull(resposta.getBody());
        assertEquals(new BigDecimal("60.00"), resposta.getBody().getSaldo());
        verify(transacaoService, times(1)).sacar(contaId, dto);
    }

    @Test
    @DisplayName("Deve propagar SaldoInsuficienteException quando saldo for insuficiente no saque")
    void devePropagarSaldoInsuficienteNoSaque() {
        Long contaId = 1L;
        TransacaoValorDTO dto = new TransacaoValorDTO(new BigDecimal("500.00"));

        when(transacaoService.sacar(contaId, dto))
                .thenThrow(new SaldoInsuficienteException("O valor de saque é maior que o saldo em conta"));

        assertThrows(SaldoInsuficienteException.class, () -> transacaoController.saque(contaId, dto));
    }

    @Test
    @DisplayName("Deve transferir com sucesso delegando para o TransacaoService")
    void deveTransferirComSucesso() {
        TransferenciaRequestDTO dto = new TransferenciaRequestDTO(1L, 2L, new BigDecimal("100.00"));

        doNothing().when(transacaoService).transferir(dto);

        ResponseEntity<String> resposta = transacaoController.transferir(dto);

        assertEquals(200, resposta.getStatusCode().value());
        assertEquals("Transferencia realizada com sucesso", resposta.getBody());
        verify(transacaoService, times(1)).transferir(dto);
    }

    @Test
    @DisplayName("Deve propagar OperacaoInvalidaException em transferência inválida")
    void devePropagarErroEmTransferenciaInvalida() {
        TransferenciaRequestDTO dto = new TransferenciaRequestDTO(1L, 1L, new BigDecimal("100.00"));

        doThrow(new OperacaoInvalidaException("A conta de origem não pode ser a mesma que a de destino"))
                .when(transacaoService).transferir(dto);

        assertThrows(OperacaoInvalidaException.class, () -> transacaoController.transferir(dto));
    }

    @Test
    @DisplayName("Deve listar todas as transações com sucesso")
    void deveListarTodasAsTransacoes() {
        List<Transacao> listaSimulada = List.of(new Transacao(), new Transacao());
        when(transacaoService.listarTodas()).thenReturn(listaSimulada);

        List<Transacao> listaRetornada = transacaoController.listarTodas();

        assertNotNull(listaRetornada);
        assertEquals(2, listaRetornada.size());
    }

    @Test
    @DisplayName("Deve buscar extrato de uma conta por ID com sucesso")
    void deveBuscarTransacaoPorIdComSucesso() {
        Long contaId = 1L;
        Transacao transacaoSimulada = new Transacao();
        transacaoSimulada.setId(100L);

        when(transacaoService.listarExtratoPorConta(contaId)).thenReturn(List.of(transacaoSimulada));

        ResponseEntity<List<Transacao>> resposta = transacaoController.listarContaPorId(contaId);

        assertEquals(200, resposta.getStatusCode().value());
        assertNotNull(resposta.getBody());
        assertEquals(1, resposta.getBody().size());
    }
}
