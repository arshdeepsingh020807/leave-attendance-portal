package com.leavedesk.auth;

import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.leavedesk.support.IntegrationTest;

/**
 * For tests that need account email "configured". Every subclass shares one application context, because they
 * declare the same mock.
 */
public abstract class MailingIntegrationTest extends IntegrationTest {

    @MockitoBean
    protected AccountMailer mailer;
}
