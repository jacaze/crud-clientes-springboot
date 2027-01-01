package com.example.crud_banco_springboot.exception;

/**
 * Exceção lançada quando a conta não possui saldo suficiente para saque ou transferência.
 */
public class SaldoInsuficienteException extends RuntimeException {

    public SaldoInsuficienteException(String message) {
        super(message);
    }
}
