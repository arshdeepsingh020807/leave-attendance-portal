package com.leavedesk.auth;

import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * For tests that need account email "configured". Every subclass shares one application context, because they
 * declare the same mock.
 */
public abstract class MailingIntegrationTest extends SignedInIntegrationTest {

    @MockitoBean
    protected AccountMailer mailer;
}
