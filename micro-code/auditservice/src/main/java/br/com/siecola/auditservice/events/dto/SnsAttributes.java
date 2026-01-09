package br.com.siecola.auditservice.events.dto;

public record SnsAttributes(
        SnsMessageAttribute traceId,
        SnsMessageAttribute eventType,
        SnsMessageAttribute requestId
) {
}
