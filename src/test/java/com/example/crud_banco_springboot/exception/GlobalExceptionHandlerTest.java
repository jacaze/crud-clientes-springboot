package com.example.crud_banco_springboot.exception;

import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("Deve formatar erros de validação em resposta HTTP 400 sem vazar stack trace")
    void deveFormatarErrosDeValidacao() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "transacaoValorDTO");
        bindingResult.addError(new FieldError("transacaoValorDTO", "valor", "O valor deve ser maior que zero"));

        MethodParameter parameter = mock(MethodParameter.class);
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<Map<String, Object>> response = handler.handleValidationErrors(ex);

        assertEquals(400, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().get("status"));
        assertEquals("Erro de validação nos dados enviados", response.getBody().get("erro"));

        @SuppressWarnings("unchecked")
        Map<String, String> campos = (Map<String, String>) response.getBody().get("campos");
        assertNotNull(campos);
        assertEquals("O valor deve ser maior que zero", campos.get("valor"));
    }

    @Test
    @DisplayName("Deve tratar JSON malformado com HTTP 400 amigável")
    void deveTratarJsonMalformado() {
        HttpMessageNotReadableException ex = mock(HttpMessageNotReadableException.class);

        ResponseEntity<Map<String, Object>> response = handler.handleMalformedJson(ex);

        assertEquals(400, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().get("status"));
        assertEquals("Requisição malformada", response.getBody().get("erro"));
    }

    @Test
    @DisplayName("Deve tratar RecursoNaoEncontradoException com HTTP 404")
    void deveTratarRecursoNaoEncontrado() {
        ResponseEntity<Map<String, Object>> response =
                handler.handleNotFound(new RecursoNaoEncontradoException("Conta não encontrada"));

        assertEquals(404, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("Conta não encontrada", response.getBody().get("mensagem"));
    }

    @Test
    @DisplayName("Deve tratar OperacaoInvalidaException e SaldoInsuficienteException com HTTP 400")
    void deveTratarOperacaoInvalidaESaldoInsuficiente() {
        ResponseEntity<Map<String, Object>> resSaldo =
                handler.handleBadRequest(new SaldoInsuficienteException("Saldo insuficiente"));
        assertEquals(400, resSaldo.getStatusCode().value());
        assertEquals("Saldo insuficiente", resSaldo.getBody().get("mensagem"));

        ResponseEntity<Map<String, Object>> resOperacao =
                handler.handleBadRequest(new OperacaoInvalidaException("Valor inválido"));
        assertEquals(400, resOperacao.getStatusCode().value());
        assertEquals("Valor inválido", resOperacao.getBody().get("mensagem"));
    }

    @Test
    @DisplayName("Deve tratar falhas de lock pessimista e otimista com HTTP 409 Conflict")
    void deveTratarConflitoDeConcorrencia() {
        ResponseEntity<Map<String, Object>> resPessimista =
                handler.handleConcurrencyConflict(new PessimisticLockingFailureException("Lock timeout"));
        assertEquals(409, resPessimista.getStatusCode().value());
        assertEquals("Conflito de concorrência", resPessimista.getBody().get("erro"));

        ResponseEntity<Map<String, Object>> resOtimista =
                handler.handleConcurrencyConflict(new OptimisticLockException("Row updated"));
        assertEquals(409, resOtimista.getStatusCode().value());
        assertEquals(409, resOtimista.getBody().get("status"));
    }
}
