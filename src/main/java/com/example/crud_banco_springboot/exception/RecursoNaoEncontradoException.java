package com.example.crud_banco_springboot.exception;

/**
 * Exceção lançada quando um recurso (ex: conta bancária, cliente) não é encontrado.
 */
public class RecursoNaoEncontradoException extends RuntimeException {

    public RecursoNaoEncontradoException(String message) {
        super(message);
    }
}
