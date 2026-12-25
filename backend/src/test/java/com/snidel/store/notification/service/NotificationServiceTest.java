package com.snidel.store.notification.service;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.notification.channel.EmailNotificationChannel;
import com.snidel.store.notification.channel.InAppNotificationChannel;
import com.snidel.store.notification.domain.NotificationType;
import com.snidel.store.notification.repository.NotificationRepository;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private IdentityApi identityApi;
    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;
    @Mock
    private JavaMailSender mailSender;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void inAppChannel_skipsInsertForGuestUser() {
        InAppNotificationChannel channel = new InAppNotificationChannel(notificationRepository);
        channel.send(null, "guest@snidel.vn", NotificationType.ORDER_PLACED, "Title", "Body", "SO-2026-1");
        verify(notificationRepository, never()).save(any());

        channel.send(10L, "u@snidel.vn", NotificationType.ORDER_PLACED, "Title", "Body", "SO-2026-1");
        verify(notificationRepository).save(any());
    }

    @Test
    void emailChannel_blankMailHost_skipsSendingWithoutTouchingSender() {
        EmailNotificationChannel channel = new EmailNotificationChannel(mailSenderProvider, "", "no-reply@snidel.vn");
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        channel.send(10L, "u@snidel.vn", NotificationType.ORDER_PLACED, "Title", "Body", "SO-2026-1");

        verifyNoInteractions(mailSender);
    }

    @Test
    void emailChannel_mailHostConfigured_setsFromAddress() {
        EmailNotificationChannel channel = new EmailNotificationChannel(mailSenderProvider, "smtp.example.com", "no-reply@snidel.vn");
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        channel.send(10L, "u@snidel.vn", NotificationType.ORDER_PLACED, "Title", "Body", "SO-2026-1");

        org.mockito.ArgumentCaptor<SimpleMailMessage> captor =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        assertThat(captor.getValue().getFrom()).isEqualTo("no-reply@snidel.vn");
        assertThat(captor.getValue().getTo()).containsExactly("u@snidel.vn");
    }

    @Test
    void emailChannel_blankMailFrom_sendsWithoutFrom() {
        EmailNotificationChannel channel = new EmailNotificationChannel(mailSenderProvider, "smtp.example.com", "");
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        channel.send(10L, "u@snidel.vn", NotificationType.ORDER_PLACED, "Title", "Body", "SO-2026-1");

        org.mockito.ArgumentCaptor<SimpleMailMessage> captor =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        assertThat(captor.getValue().getFrom()).isNull();
    }

    @Test
    void markAsRead_whenNotOwnedOrMissing_throws404() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(10L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(notificationRepository.markAsRead(999L, 10L)).thenReturn(0);

        assertThatThrownBy(() -> notificationService.markAsRead("uid-1", 999L))
                .isInstanceOf(NotFoundException.class);

        notificationService.markAllAsRead("uid-1");
        verify(notificationRepository).markAllAsRead(10L);
    }
}
