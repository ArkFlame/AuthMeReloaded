package fr.xephi.authme.data;

import fr.xephi.authme.initialization.HasCleanup;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.PlayerUtils;
import fr.xephi.authme.util.expiring.TimedCounter;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static fr.xephi.authme.util.Utils.MILLIS_PER_MINUTE;

/**
 * Manager for handling temporary bans.
 */
public class TempbanManager implements SettingsDependent, HasCleanup {

    private final Map<String, TimedCounter<String>> ipLoginFailureCounts;
    private final BukkitService bukkitService;
    private final Messages messages;

    // Written by reload() on the main thread, read from async login and cleanup threads.
    private volatile boolean isEnabled;
    private volatile int threshold;
    private volatile int length;
    private volatile long resetThreshold;
    private volatile String customCommand;

    @Inject
    TempbanManager(BukkitService bukkitService, Messages messages, Settings settings) {
        this.ipLoginFailureCounts = new ConcurrentHashMap<>();
        this.bukkitService = bukkitService;
        this.messages = messages;
        reload(settings);
    }

    /**
     * Increases the failure count for the given IP address/username combination.
     *
     * @param address The player's IP address
     * @param name The username
     */
    public void increaseCount(String address, String name) {
        if (isEnabled) {
            String key = name.toLowerCase(Locale.ROOT);
            // compute() is atomic on the ConcurrentHashMap: a concurrent cleanup cannot drop the counter
            // between the lookup and the increment, and no failure is counted twice.
            ipLoginFailureCounts.compute(address, (ip, counter) -> {
                TimedCounter<String> countsByName = counter == null
                    ? new TimedCounter<>(resetThreshold, TimeUnit.MINUTES) : counter;
                countsByName.increment(key);
                return countsByName;
            });
        }
    }

    /**
     * Set the failure count for a given IP address / username combination to 0.
     *
     * @param address The IP address
     * @param name The username
     */
    public void resetCount(String address, String name) {
        // Always clear, even if tempban was disabled at login time: otherwise a later re-enable would
        // immediately ban the player for failures predating a successful login.
        TimedCounter<String> counter = ipLoginFailureCounts.get(address);
        if (counter != null) {
            counter.remove(name.toLowerCase(Locale.ROOT));
        }
    }

    /**
     * Return whether the IP address should be tempbanned.
     *
     * @param address The player's IP address
     * @return True if the IP should be tempbanned
     */
    public boolean shouldTempban(String address) {
        TimedCounter<String> countsByName = isEnabled ? ipLoginFailureCounts.get(address) : null;
        return countsByName != null && countsByName.total() >= threshold;
    }

    /**
     * Tempban a player's IP address for failing to log in too many times.
     * This calculates the expire time based on the time the method was called.
     *
     * @param player The player to tempban
     */
    public void tempbanPlayer(final Player player) {
        if (isEnabled && player.getAddress() != null) {
            final String name = player.getName();
            final String ip = PlayerUtils.getPlayerIp(player);
            final String reason = messages.retrieveSingle(player, MessageKey.TEMPBAN_MAX_LOGINS);

            final Date expires = new Date(System.currentTimeMillis() + length * MILLIS_PER_MINUTE);

            if (customCommand.isEmpty()) {
                bukkitService.runOnGlobalRegion(() -> bukkitService.banIp(ip, reason, expires, "AuthMe"));
                bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> player.kickPlayer(reason));
            } else {
                String command = customCommand
                    .replace("%player%", name)
                    .replace("%ip%", ip);
                bukkitService.runOnGlobalRegion(() -> bukkitService.dispatchConsoleCommand(command));
            }

            ipLoginFailureCounts.remove(ip);
        }
    }

    @Override
    public void reload(Settings settings) {
        this.isEnabled = settings.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS);
        this.threshold = settings.getProperty(SecuritySettings.MAX_LOGIN_TEMPBAN);
        this.length = settings.getProperty(SecuritySettings.TEMPBAN_LENGTH);
        this.resetThreshold = settings.getProperty(SecuritySettings.TEMPBAN_MINUTES_BEFORE_RESET);
        this.customCommand = settings.getProperty(SecuritySettings.TEMPBAN_CUSTOM_COMMAND);
        // Apply the new reset window to counters created before the reload as well.
        for (TimedCounter<String> counts : ipLoginFailureCounts.values()) {
            counts.setExpiration(resetThreshold, TimeUnit.MINUTES);
        }
    }

    @Override
    public void performCleanup() {
        // One pass over the counters: remove expired entries and drop empty counters as we go.
        Iterator<TimedCounter<String>> iterator = ipLoginFailureCounts.values().iterator();
        while (iterator.hasNext()) {
            TimedCounter<String> countsByIp = iterator.next();
            countsByIp.removeExpiredEntries();
            if (countsByIp.isEmpty()) {
                iterator.remove();
            }
        }
    }
}
