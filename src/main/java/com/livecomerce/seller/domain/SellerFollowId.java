package com.livecomerce.seller.domain;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class SellerFollowId implements Serializable {

    private UUID followerId;
    private UUID sellerId;
}
