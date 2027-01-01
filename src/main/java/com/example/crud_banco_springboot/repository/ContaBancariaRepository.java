package com.example.crud_banco_springboot.repository;

import com.example.crud_banco_springboot.model.ContaBancaria;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ContaBancariaRepository extends JpaRepository<ContaBancaria, Long> {

    /**
     * Busca a conta adquirindo lock pessimista de escrita (SELECT ... FOR UPDATE)
     * para serializar alterações concorrentes de saldo e evitar condições de corrida (SEC-05).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("SELECT c FROM ContaBancaria c WHERE c.id = :id")
    Optional<ContaBancaria> findByIdWithLock(@Param("id") Long id);
}
