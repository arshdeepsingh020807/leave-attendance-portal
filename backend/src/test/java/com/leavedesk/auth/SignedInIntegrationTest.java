package com.leavedesk.auth;

import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData.Person;

/**
 * {@code TestData.person()} reads the principal before Hibernate flushes the new user's roles, so the principal it
 * returns has no roles or permissions. Tests of permission-protected endpoints authenticate with a freshly read one.
 */
public abstract class SignedInIntegrationTest extends IntegrationTest {

    protected RequestPostProcessor signedIn(Person person) {
        return as(data.principal(person));
    }
}
