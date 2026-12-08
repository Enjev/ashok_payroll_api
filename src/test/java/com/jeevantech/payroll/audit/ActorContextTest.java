package com.jeevantech.payroll.audit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ActorContextTest {

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static void signIn(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, List.of()));
    }

    @Test
    void workWithNoUserIsSystem() {
        assertEquals("", ActorContext.current().username());
        assertEquals(ActorContext.SYSTEM, ActorContext.current().usernameOrSystem());
    }

    @Test
    void backgroundThreadGetsTheCallersNameButNotTheirSession() throws InterruptedException {
        signIn("support@example.test");
        AtomicReference<String> name = new AtomicReference<>();
        AtomicReference<Object> session = new AtomicReference<>("unset");
        Runnable task = ActorContext.wrap(() -> {
            name.set(ActorContext.current().username());
            session.set(SecurityContextHolder.getContext().getAuthentication());
        });
        SecurityContextHolder.clearContext();

        Thread thread = new Thread(task);
        thread.start();
        thread.join();

        assertEquals("support@example.test", name.get());
        assertNull(session.get());
    }

    @Test
    void carriedNameDoesNotStayOnThePooledThread() {
        signIn("support@example.test");
        Runnable task = ActorContext.wrap(() -> { });
        SecurityContextHolder.clearContext();

        task.run();

        assertEquals("", ActorContext.current().username());
    }
}
