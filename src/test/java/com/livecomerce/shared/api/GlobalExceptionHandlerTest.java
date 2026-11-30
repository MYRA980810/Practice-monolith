package com.livecomerce.shared.api;

import com.livecomerce.shared.DomainException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private static DomainException domainError(String code) {
        return new DomainException("boom") {
            @Override public URI getType() { return URI.create("https://livecomerce.com/errors/test"); }
            @Override public HttpStatus getStatus() { return HttpStatus.BAD_REQUEST; }
            @Override public String getCode() { return code; }
        };
    }

    @Test
    void domainException_withCode_exposesItAsAProblemProperty() {
        var detail = handler.handleDomain(domainError("SOME_CODE"));

        assertThat(detail.getStatus()).isEqualTo(400);
        assertThat(detail.getType()).hasToString("https://livecomerce.com/errors/test");
        assertThat(detail.getDetail()).isEqualTo("boom");
        assertThat(detail.getProperties()).containsEntry("code", "SOME_CODE");
    }

    @Test
    void domainException_withoutCode_hasNoCodeProperty() {
        var detail = handler.handleDomain(domainError(null));

        assertThat(detail.getProperties() == null || !detail.getProperties().containsKey("code")).isTrue();
    }
}
