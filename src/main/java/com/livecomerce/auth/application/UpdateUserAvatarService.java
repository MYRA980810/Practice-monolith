package com.livecomerce.auth.application;

import com.livecomerce.auth.application.port.in.UpdateUserAvatarUseCase;
import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.application.port.out.SaveUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.SellerIdentityChangedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class UpdateUserAvatarService implements UpdateUserAvatarUseCase {

    private final LoadUserPort loadUserPort;
    private final SaveUserPort saveUserPort;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public String updateAvatar(UpdateUserAvatarCommand command) {
        var user = loadUserPort.loadById(command.userId())
                .orElseThrow(ContactNotFoundException::new);
        user.updateAvatar(command.avatarUrl());
        var saved = saveUserPort.save(user);
        if (saved.getRole() == Role.SELLER) {
            eventPublisher.publishEvent(new SellerIdentityChangedEvent(saved.getId()));
        }
        return saved.getAvatarUrl();
    }
}
