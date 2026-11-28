package com.leavedesk.auth;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.leavedesk.common.time.OrgTime;

/**
 * Delivers account emails through the configured SMTP server. Messages leave only after the surrounding transaction
 * commits (so a link is never mailed for a token that was rolled back) and on a background thread, so a request that
 * sends mail takes as long as one that does not and response times reveal nothing about which accounts exist.
 */
@Component
class SmtpAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpAccountMailer.class);
    private static final DateTimeFormatter EXPIRY = DateTimeFormatter.ofPattern("d MMMM yyyy 'at' HH:mm z",
            Locale.ENGLISH);

    private final JavaMailSender sender;
    private final String from;
    private final OrgTime time;
    private final Executor executor;

    @Autowired
    SmtpAccountMailer(ObjectProvider<JavaMailSender> sender, @Value("${spring.mail.host:}") String host,
            @Value("${app.mail-from}") String from, OrgTime time) {
        this(host.isBlank() ? null : sender.getIfAvailable(), from, time,
                task -> Thread.ofVirtual().name("account-mail").start(task));
    }

    SmtpAccountMailer(JavaMailSender sender, String from, OrgTime time, Executor executor) {
        this.sender = sender;
        this.from = from;
        this.time = time;
        this.executor = executor;
    }

    @Override
    public boolean enabled() {
        return sender != null;
    }

    @Override
    public void sendPasswordReset(String to, String name, String link, Instant expiresAt) {
        send(to, "Reset your LeaveDesk password", """
                Hello %s,

                We received a request to reset your LeaveDesk password. Open this link to choose a new one:

                %s

                The link works once and expires on %s. If you did not ask for this, you can ignore this email; \
                your password has not changed.
                """.formatted(name, link, EXPIRY.format(time.zoned(expiresAt))));
    }

    @Override
    public void sendAccountSetup(String to, String name, String link, Instant expiresAt) {
        send(to, "Set up your LeaveDesk account", """
                Hello %s,

                An account has been created for you on LeaveDesk. Open this link to choose your password and sign in:

                %s

                The link works once and expires on %s.
                """.formatted(name, link, EXPIRY.format(time.zoned(expiresAt))));
    }

    private void send(String to, String subject, String text) {
        if (sender == null) {
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        Runnable dispatch = () -> executor.execute(() -> deliver(message));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch.run();
                }
            });
        } else {
            dispatch.run();
        }
    }

    private void deliver(SimpleMailMessage message) {
        try {
            sender.send(message);
        } catch (MailException ex) {
            // The exception text can quote the message, which contains the link, so only its type is logged.
            log.warn("Could not send an account email: {}", ex.getClass().getSimpleName());
        }
    }
}
