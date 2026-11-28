package com.leavedesk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.leavedesk.common.time.OrgTime;

@Tag("REQ-AUTH-05")
class SmtpAccountMailerTest {

    private static final Instant EXPIRES = Instant.parse("2026-03-01T10:30:00Z");
    private static final String LINK = "https://leave.example.com/reset-password?token=abc";

    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final OrgTime time = mock(OrgTime.class);
    private SmtpAccountMailer mailer;

    @BeforeEach
    void setUp() {
        when(time.zoned(any())).thenAnswer(call -> call.<Instant>getArgument(0).atZone(ZoneId.of("Asia/Kolkata")));
        mailer = new SmtpAccountMailer(sender, "no-reply@leave.example.com", time, Runnable::run);
    }

    private SimpleMailMessage sent() {
        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        return message.getValue();
    }

    @Test
    void resetEmailCarriesTheLinkAndTheExpiryInTheOrganisationsZone() {
        mailer.sendPasswordReset("asha@example.com", "Asha", LINK, EXPIRES);

        SimpleMailMessage message = sent();
        assertThat(message.getFrom()).isEqualTo("no-reply@leave.example.com");
        assertThat(message.getTo()).containsExactly("asha@example.com");
        assertThat(message.getSubject()).isEqualTo("Reset your LeaveDesk password");
        assertThat(message.getText()).contains("Hello Asha,", LINK, "1 March 2026 at 16:00 IST");
    }

    @Test
    void setupEmailInvitesTheNewEmployee() {
        mailer.sendAccountSetup("ravi@example.com", "Ravi", LINK, EXPIRES);

        SimpleMailMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Set up your LeaveDesk account");
        assertThat(message.getText()).contains("Hello Ravi,", "An account has been created", LINK);
    }

    @Test
    void insideATransactionMailLeavesOnlyAfterTheCommit() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            mailer.sendPasswordReset("asha@example.com", "Asha", LINK, EXPIRES);
            verify(sender, never()).send(any(SimpleMailMessage.class));

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            sent();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void deliveryFailuresAreSwallowedSoTheRequestStillSucceeds() {
        doThrow(new MailSendException("Connection refused")).when(sender).send(any(SimpleMailMessage.class));
        mailer.sendPasswordReset("asha@example.com", "Asha", LINK, EXPIRES);
        verify(sender).send(any(SimpleMailMessage.class));
    }

    @Test
    void withoutAMailHostNothingIsSent() {
        ObjectProvider<JavaMailSender> provider = mock();
        when(provider.getIfAvailable()).thenReturn(sender);
        SmtpAccountMailer disabled = new SmtpAccountMailer(provider, " ", "no-reply@leave.example.com", time);

        assertThat(disabled.enabled()).isFalse();
        disabled.sendPasswordReset("asha@example.com", "Asha", LINK, EXPIRES);
        verify(sender, never()).send(any(SimpleMailMessage.class));
        assertThat(new SmtpAccountMailer(provider, "smtp.example.com", "no-reply@leave.example.com", time).enabled())
                .isTrue();
    }
}
