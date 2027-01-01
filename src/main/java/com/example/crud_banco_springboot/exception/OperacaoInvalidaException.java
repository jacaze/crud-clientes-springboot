package com.example.crud_banco_springboot.exception;

/**
 * Exceção lançada quando uma operação bancária viola uma regra de negócio (ex: valor inválido, mesma conta).
 */
public class OperacaoInvalidaException extends RuntimeException {

    public OperacaoInvalidaException(String message) {
        super(message);
    }
}
