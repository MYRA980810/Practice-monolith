package com.livecomerce.seller.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;

/** A seller's followers list is visible only to that seller. */
public class FollowersListForbiddenException extends DomainException {

    public static final String CODE = "FOLLOWERS_LIST_FORBIDDEN";

    public FollowersListForbiddenException() {
        super("Only the seller can see their followers list");
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/followers-list-forbidden");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.FORBIDDEN;
    }

    @Override
    public String getCode() {
        return CODE;
    }
}
