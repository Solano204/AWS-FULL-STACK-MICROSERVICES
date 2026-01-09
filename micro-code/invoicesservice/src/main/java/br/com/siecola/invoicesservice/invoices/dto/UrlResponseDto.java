package br.com.siecola.invoicesservice.invoices.dto;

public record UrlResponseDto(
        String url,
        int expireIn,
        String transactionId
) {
}
