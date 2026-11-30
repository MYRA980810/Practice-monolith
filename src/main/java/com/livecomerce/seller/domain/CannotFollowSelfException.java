package com.livecomerce.seller.domain;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;

/** A seller tried to follow their own account. */
public class CannotFollowSelfException extends DomainException {

    public static final String CODE = "CANNOT_FOLLOW_SELF";

    public CannotFollowSelfException() {
        super("A seller cannot follow themselves");
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/cannot-follow-self");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.UNPROCESSABLE_ENTITY;
    }

    @Override
    public String getCode() {
        return CODE;
    }
}
