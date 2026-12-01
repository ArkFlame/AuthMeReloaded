package fr.xephi.authme.service;

import fr.xephi.authme.datasource.DataSourceType;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.BackupSettings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link BackupService}.
 */
@ExtendWith(MockitoExtension.class)
class BackupServiceTest {

    @TempDir
    File tempFolder;

    @Mock
    private Settings settings;

    @Mock
    private CommandSender sender;

    @Test
    void shouldRunBackupOffTheCallingThread() throws IOException, InterruptedException {
        // given
        enableSqliteBackup();
        assertTrue(new File(tempFolder, "authme.db").createNewFile());
        ExecutorService executor = Executors.newSingleThreadExecutor();
        BackupService service = new BackupService(tempFolder, settings, inlineScheduler(), executor);
        CountDownLatch finished = new CountDownLatch(1);
        AtomicReference<Thread> senderThread = new AtomicReference<>();
        AtomicReference<String> message = new AtomicReference<>();
        doAnswer(invocation -> {
            senderThread.set(Thread.currentThread());
            message.set(invocation.getArgument(0));
            finished.countDown();
            return null;
        }).when(sender).sendMessage(anyString());
        // when
        service.doBackup(BackupService.BackupCause.COMMAND, sender);
        // then
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        assertNotSame(Thread.currentThread(), senderThread.get());
        assertThat(message.get(), containsString("A backup has been performed successfully"));
        File[] backups = new File(tempFolder, "backups").listFiles();
        assertTrue(backups != null && backups.length > 0);
        executor.shutdownNow();
    }

    @Test
    void shouldRejectOverlappingBackups() {
        // given
        enableSqliteBackup();
        ExecutorService executor = mock(ExecutorService.class);
        BackupService service = new BackupService(tempFolder, settings, inlineScheduler(), executor);
        // when - the first backup is queued but never runs, so it stays in progress
        service.doBackup(BackupService.BackupCause.COMMAND, sender);
        service.doBackup(BackupService.BackupCause.COMMAND, sender);
        // then
        verify(executor, times(1)).execute(any(Runnable.class));
        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(messages.capture());
        assertThat(messages.getValue(), containsString("already in progress"));
    }

    @Test
    void shouldAllowBackupsAfterRejectedSubmission() {
        // given
        enableSqliteBackup();
        ExecutorService executor = mock(ExecutorService.class);
        doThrow(new RejectedExecutionException("Executor is shut down")).when(executor).execute(any(Runnable.class));
        BackupService service = new BackupService(tempFolder, settings, inlineScheduler(), executor);
        // when
        service.doBackup(BackupService.BackupCause.COMMAND, sender);
        service.doBackup(BackupService.BackupCause.COMMAND, sender);
        // then - the in-progress flag is released even when the executor rejects the task
        verify(executor, times(2)).execute(any(Runnable.class));
        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(sender, times(2)).sendMessage(messages.capture());
        assertThat(messages.getAllValues().get(0), containsString("Error while scheduling a backup"));
    }

    @Test
    void shouldShutDownExecutorOnShutdown() throws InterruptedException {
        // given
        ExecutorService executor = mock(ExecutorService.class);
        given(executor.awaitTermination(anyLong(), eq(TimeUnit.SECONDS))).willReturn(true);
        BackupService service = new BackupService(tempFolder, settings, inlineScheduler(), executor);
        // when
        service.shutdown();
        // then
        verify(executor).shutdown();
        verify(executor).awaitTermination(anyLong(), eq(TimeUnit.SECONDS));
        verify(executor, never()).shutdownNow();
    }

    @Test
    void shouldDispatchSuccessFeedbackOnMainThread() throws IOException, InterruptedException {
        // given
        enableSqliteBackup();
        assertTrue(new File(tempFolder, "authme.db").createNewFile());
        // when / then
        assertFeedbackIsScheduledOnMainThread("A backup has been performed successfully");
    }

    @Test
    void shouldDispatchFailureFeedbackOnMainThread() throws InterruptedException {
        // given - the database file is missing, so the file copy fails
        enableSqliteBackup();
        // when / then
        assertFeedbackIsScheduledOnMainThread("Error while performing a backup");
    }

    private void assertFeedbackIsScheduledOnMainThread(String expectedMessage) throws InterruptedException {
        ExecutorService executor = mock(ExecutorService.class);
        AtomicReference<Runnable> backupTask = new AtomicReference<>();
        doAnswer(invocation -> {
            backupTask.set(invocation.getArgument(0));
            return null;
        }).when(executor).execute(any(Runnable.class));

        BukkitService bukkitService = mock(BukkitService.class);
        AtomicReference<Runnable> feedbackTask = new AtomicReference<>();
        doAnswer(invocation -> {
            feedbackTask.set(invocation.getArgument(0));
            return null;
        }).when(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(any(Runnable.class));

        BackupService service = new BackupService(tempFolder, settings, bukkitService, executor);
        service.doBackup(BackupService.BackupCause.COMMAND, sender);

        Thread backupThread = new Thread(backupTask.get(), "test-backup");
        backupThread.start();
        backupThread.join();
        // the backup executor hands the result to the scheduler but never sends it itself
        verify(sender, never()).sendMessage(anyString());
        assertNotNull(feedbackTask.get());

        AtomicReference<String> feedbackThread = new AtomicReference<>();
        Thread mainThread = new Thread(() -> {
            feedbackThread.set(Thread.currentThread().getName());
            feedbackTask.get().run();
        }, "test-main");
        mainThread.start();
        mainThread.join();

        assertEquals("test-main", feedbackThread.get());
        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(messages.capture());
        assertThat(messages.getValue(), containsString(expectedMessage));
    }

    private static BukkitService inlineScheduler() {
        BukkitService bukkitService = mock(BukkitService.class);
        lenient().doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(any(Runnable.class));
        return bukkitService;
    }

    private void enableSqliteBackup() {
        given(settings.getProperty(BackupSettings.ENABLED)).willReturn(true);
        lenient().when(settings.getProperty(DatabaseSettings.BACKEND)).thenReturn(DataSourceType.SQLITE);
        lenient().when(settings.getProperty(DatabaseSettings.MYSQL_DATABASE)).thenReturn("authme");
    }
}
