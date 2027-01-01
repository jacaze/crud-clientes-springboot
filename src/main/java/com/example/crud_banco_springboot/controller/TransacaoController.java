package com.example.crud_banco_springboot.controller;

import com.example.crud_banco_springboot.dto.TransacaoValorDTO;
import com.example.crud_banco_springboot.dto.TransferenciaRequestDTO;
import com.example.crud_banco_springboot.model.ContaBancaria;
import com.example.crud_banco_springboot.model.Transacao;
import com.example.crud_banco_springboot.service.TransacaoService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/transacoes")
public class TransacaoController {

    private final TransacaoService transacaoService;

    public TransacaoController(TransacaoService transacaoService) {
        this.transacaoService = transacaoService;
    }

    @GetMapping
    public List<Transacao> listarTodas() {
        return transacaoService.listarTodas();
    }

    @GetMapping("/conta/{id}")
    public ResponseEntity<List<Transacao>> listarContaPorId(@PathVariable Long id) {
        return ResponseEntity.ok(transacaoService.listarExtratoPorConta(id));
    }

    @PostMapping("/deposito/{id}")
    public ResponseEntity<ContaBancaria> depositar(@PathVariable Long id, @Valid @RequestBody TransacaoValorDTO dto) {
        ContaBancaria contaAtualizada = transacaoService.depositar(id, dto);
        return ResponseEntity.ok(contaAtualizada);
    }

    @PostMapping("/saque/{id}")
    public ResponseEntity<ContaBancaria> saque(@PathVariable Long id, @Valid @RequestBody TransacaoValorDTO dto) {
        ContaBancaria contaAtualizada = transacaoService.sacar(id, dto);
        return ResponseEntity.ok(contaAtualizada);
    }

    @PostMapping("/transferencia")
    public ResponseEntity<String> transferir(@Valid @RequestBody TransferenciaRequestDTO dto) {
        transacaoService.transferir(dto);
        return ResponseEntity.ok("Transferencia realizada com sucesso");
    }
}
