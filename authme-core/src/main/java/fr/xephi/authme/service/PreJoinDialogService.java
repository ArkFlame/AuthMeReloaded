package fr.xephi.authme.service;

import javax.inject.Inject;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Stores transient dialog state between Paper/Folia's configuration phase and the actual join.
 * <p>
 * State belongs to a session opened for one configuration-phase connection, never to a player name
 * or profile id: those are shared by every connection authenticating as the same player on an
 * offline-mode server, so a later connection could otherwise consume or wipe the state of the one
 * that is still authenticating.
 */
public class PreJoinDialogService {

    private static final long SESSION_TTL_NANOS = TimeUnit.MINUTES.toNanos(10);
    private static final long SWEEP_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(1);

    private final AtomicLong nextSessionId = new AtomicLong();
    /** Guarded by {@link #nameLock}: a name must never point at another connection's session. */
    private final Map<String, Long> sessionByName = new HashMap<>();
    private final Object nameLock = new Object();
    private final Map<Long, DialogSession> sessions = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private volatile long lastSweepNanos;

    @Inject
    public PreJoinDialogService() {
        this(System::nanoTime);
    }

    PreJoinDialogService(LongSupplier clock) {
        this.clock = clock;
        this.lastSweepNanos = clock.getAsLong() - SWEEP_INTERVAL_NANOS;
    }

    /**
     * Opens a session for a connection entering the configuration phase, dropping the state of any
     * earlier session for that name so it can never be inherited.
     *
     * @param normalizedName the player name in lowercase
     * @return the id identifying this session in every other call
     */
    public long openSession(String normalizedName) {
        long now = clock.getAsLong();
        sweepAbandoned(now);
        long sessionId = nextSessionId.incrementAndGet();
        sessions.put(sessionId, new DialogSession(normalizedName, now));

        synchronized (nameLock) {
            Long previousId = sessionByName.put(normalizedName, sessionId);
            if (previousId != null) {
                sessions.remove(previousId);
            }
        }
        return sessionId;
    }

    public void retireSession(long sessionId) {
        DialogSession session = sessions.remove(sessionId);
        if (session != null) {
            synchronized (nameLock) {
                sessionByName.remove(session.name, sessionId);
            }
        }
    }

    /**
     * Consumes everything the player's session holds, at once so that nothing can be left half-read.
     *
     * @param normalizedName the player name in lowercase
     * @return the pending state, or {@link PendingDialogState#NONE} if the player has no session
     */
    public PendingDialogState consumeSession(String normalizedName) {
        Long sessionId;
        synchronized (nameLock) {
            sessionId = sessionByName.remove(normalizedName);
        }
        DialogSession session = sessionId == null ? null : sessions.remove(sessionId);
        return session == null ? PendingDialogState.NONE : new PendingDialogState(session.loginPassword,
            session.recoveryEmail, session.registration, session.skipPostJoinDialog, session.forceLogin,
            session.kickMessage);
    }

    public void storePendingLoginPassword(long sessionId, String password) {
        withSession(sessionId, session -> session.loginPassword = password);
    }

    public void storePendingRecoveryEmail(long sessionId, String email) {
        withSession(sessionId, session -> session.recoveryEmail = email);
    }

    public void storePendingPasswordRegistration(long sessionId, String password, String email) {
        withSession(sessionId, session -> session.registration = new PendingRegistration(password, email, false));
    }

    public void storePendingEmailRegistration(long sessionId, String email) {
        withSession(sessionId, session -> session.registration = new PendingRegistration(email, null, true));
    }

    public void markSkipPostJoinDialog(long sessionId) {
        withSession(sessionId, session -> session.skipPostJoinDialog = true);
    }

    public void storePendingKickMessage(long sessionId, String message) {
        withSession(sessionId, session -> session.kickMessage = message);
    }

    /**
     * Registers the blocking {@link CompletableFuture} used by the pre-join dialog so that
     * {@link #approvePreJoinForceLogin} can resolve it from outside the event handler thread.
     *
     * @param sessionId the session waiting on the dialog
     * @param future the future that blocks the configuration-phase thread
     */
    public void registerPreJoinFuture(long sessionId, CompletableFuture<String> future) {
        withSession(sessionId, session -> session.future = future);
    }

    public void unregisterPreJoinFuture(long sessionId) {
        withSession(sessionId, session -> session.future = null);
    }

    /** Applies a state change to a session that is still open, ignoring sessions already retired. */
    private void withSession(long sessionId, Consumer<DialogSession> action) {
        DialogSession session = sessions.get(sessionId);
        if (session != null) {
            action.accept(session);
        }
    }

    /**
     * Approves a force-login for a player currently blocked in the pre-join dialog, letting him
     * proceed to the play state where the force-login is performed. Resolved by name because a proxy
     * or the console only knows the name; unambiguous because a name has at most one session.
     *
     * @param normalizedName the player name in lowercase
     * @return {@code true} if the player was in the pre-join dialog and the approval was registered
     */
    public boolean approvePreJoinForceLogin(String normalizedName) {
        Long sessionId;
        synchronized (nameLock) {
            sessionId = sessionByName.get(normalizedName);
        }
        DialogSession session = sessionId == null ? null : sessions.get(sessionId);
        CompletableFuture<String> future = session == null ? null : session.future;
        if (future == null) {
            return false;
        }

        session.forceLogin = true;
        future.complete(null);
        return true;
    }

    /**
     * Drops connections that never reached the join phase. A session still blocking a configuration
     * thread is kept: its login timeout, not this bound, decides when it is abandoned.
     */
    private void sweepAbandoned(long now) {
        if (now - lastSweepNanos < SWEEP_INTERVAL_NANOS) {
            return;
        }
        lastSweepNanos = now;
        Iterator<Map.Entry<Long, DialogSession>> iterator = sessions.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, DialogSession> entry = iterator.next();
            DialogSession session = entry.getValue();
            CompletableFuture<String> future = session.future;
            if (now - session.createdAt > SESSION_TTL_NANOS && (future == null || future.isDone())) {
                iterator.remove();
                synchronized (nameLock) {
                    sessionByName.remove(session.name, entry.getKey());
                }
            }
        }
    }

    private static final class DialogSession {

        private final String name;
        private final long createdAt;

        // Written on the configuration-phase thread, read on the join thread
        private volatile String loginPassword;
        private volatile String recoveryEmail;
        private volatile PendingRegistration registration;
        private volatile boolean skipPostJoinDialog;
        private volatile boolean forceLogin;
        private volatile String kickMessage;
        private volatile CompletableFuture<String> future;

        DialogSession(String name, long createdAt) {
            this.name = name;
            this.createdAt = createdAt;
        }
    }

    public static final class PendingDialogState {

        public static final PendingDialogState NONE =
            new PendingDialogState(null, null, null, false, false, null);

        private final String loginPassword;
        private final String recoveryEmail;
        private final PendingRegistration registration;
        private final boolean skipPostJoinDialog;
        private final boolean forceLogin;
        private final String kickMessage;

        public PendingDialogState(String loginPassword, String recoveryEmail, PendingRegistration registration,
                                  boolean skipPostJoinDialog, boolean forceLogin, String kickMessage) {
            this.loginPassword = loginPassword;
            this.recoveryEmail = recoveryEmail;
            this.registration = registration;
            this.skipPostJoinDialog = skipPostJoinDialog;
            this.forceLogin = forceLogin;
            this.kickMessage = kickMessage;
        }

        public String loginPassword() { return loginPassword; }
        public String recoveryEmail() { return recoveryEmail; }
        public PendingRegistration registration() { return registration; }
        public boolean skipPostJoinDialog() { return skipPostJoinDialog; }
        public boolean forceLogin() { return forceLogin; }
        public String kickMessage() { return kickMessage; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            PendingDialogState that = (PendingDialogState) o;
            return skipPostJoinDialog == that.skipPostJoinDialog && forceLogin == that.forceLogin
                && Objects.equals(loginPassword, that.loginPassword) && Objects.equals(recoveryEmail, that.recoveryEmail)
                && Objects.equals(registration, that.registration)
                && Objects.equals(kickMessage, that.kickMessage);
        }

        @Override
        public int hashCode() {
            return Objects.hash(loginPassword, recoveryEmail, registration, skipPostJoinDialog, forceLogin, kickMessage);
        }

        @Override
        public String toString() {
            // never print the password
            return "PendingDialogState[recoveryEmail=" + recoveryEmail + ", registration=" + registration
                + ", skipPostJoinDialog=" + skipPostJoinDialog + ", forceLogin=" + forceLogin
                + ", kickMessage=" + kickMessage + "]";
        }
    }

    public static final class PendingRegistration {
        private final String primaryValue;
        private final String secondaryValue;
        private final boolean isEmailRegistration;

        public PendingRegistration(String primaryValue, String secondaryValue, boolean isEmailRegistration) {
            this.primaryValue = primaryValue;
            this.secondaryValue = secondaryValue;
            this.isEmailRegistration = isEmailRegistration;
        }

        public String primaryValue() { return primaryValue; }
        public String secondaryValue() { return secondaryValue; }
        public boolean isEmailRegistration() { return isEmailRegistration; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            PendingRegistration that = (PendingRegistration) o;
            return isEmailRegistration == that.isEmailRegistration && Objects.equals(primaryValue, that.primaryValue)
                && Objects.equals(secondaryValue, that.secondaryValue);
        }

        @Override
        public int hashCode() {
            return Objects.hash(primaryValue, secondaryValue, isEmailRegistration);
        }

        @Override
        public String toString() {
            // never print the values: a password registration keeps the password in them
            return "PendingRegistration[isEmailRegistration=" + isEmailRegistration + "]";
        }
    }
}
