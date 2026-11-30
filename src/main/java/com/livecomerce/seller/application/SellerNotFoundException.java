package com.livecomerce.seller.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.UUID;

public class SellerNotFoundException extends DomainException {

    public static final String CODE = "SELLER_NOT_FOUND";

    public SellerNotFoundException(UUID sellerId) {
        super("Seller not found: " + sellerId);
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/seller-not-found");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.NOT_FOUND;
    }

    @Override
    public String getCode() {
        return CODE;
    }
}
