package com.leavedesk.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import jakarta.servlet.http.Cookie;

/** Real browser-style sessions for tests that must prove a session stops working (revocation, deactivation). */
public final class Sessions {

    private Sessions() {
    }

    /** Signs in through POST /api/auth/login and returns the LDSESSION cookie. */
    public static Cookie signIn(MockMvc mvc, String email, String password) throws Exception {
        String token = UUID.randomUUID().toString();
        Cookie session = mvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", token)).header("X-XSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andReturn().getResponse().getCookie("LDSESSION");
        if (session == null) {
            throw new AssertionError("Sign-in failed for " + email);
        }
        return session;
    }

    /** The HTTP status of GET /api/auth/me with the cookie: 200 while the session lives, 401 once it has ended. */
    public static int meStatus(MockMvc mvc, Cookie session) throws Exception {
        return mvc.perform(get("/api/auth/me").cookie(session)).andReturn().getResponse().getStatus();
    }

    /** Whether sign-in with these credentials succeeds. */
    public static boolean canSignIn(MockMvc mvc, String email, String password) throws Exception {
        String token = UUID.randomUUID().toString();
        return mvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", token)).header("X-XSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andReturn().getResponse().getStatus() == 200;
    }
}
