package br.com.siecola.invoicesservice.invoices.dto;

public record InvoiceFileTransactionApiDto(
        String transactionId,
        String status) { }
