package dev.spectrecore.paper;

import dev.spectrecore.api.capability.CapabilityStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.lifecycle.RuntimeComponent;
import dev.spectrecore.content.ContentRegistry;
import dev.spectrecore.events.DefaultEventBus;
import dev.spectrecore.runtime.capability.DefaultCapabilityRegistry;
import dev.spectrecore.runtime.lifecycle.SpectreCoreRuntime;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** Paper platform entry point. Platform-specific code stays inside this module. */
public final class SpectreCorePlugin extends JavaPlugin {
    private final AtomicBoolean shuttingDown = new AtomicBoolean();
    private SpectreCoreRuntime runtime;
    private DefaultCapabilityRegistry capabilities;
    private ContentRegistry content;
    private DefaultEventBus events;
    private volatile SqliteStorageProvider storage;

    @Override
    public void onEnable() {
        getCommand("spectrecore").setExecutor(this::executeCommand);
        SqliteStorageProvider.open(getDataFolder().toPath().resolve("spectrecore.db"), 256)
                .whenComplete((provider, failure) -> {
                    if (provider != null) {
                        storage = provider;
                        if (shuttingDown.get()) {
                            closeStorage(provider);
                            return;
                        }
                    }
                    try {
                        getServer().getScheduler().runTask(this, () -> {
                            if (shuttingDown.get()) {
                                if (provider != null) {
                                    closeStorage(provider);
                                }
                                return;
                            }
                            if (failure != null) {
                                Throwable cause = failure instanceof CompletionException
                                        && failure.getCause() != null ? failure.getCause() : failure;
                                getLogger().severe("SpectreCore storage initialization failed: "
                                        + cause.getMessage());
                                getServer().getPluginManager().disablePlugin(this);
                                return;
                            }
                            startRuntime();
                        });
                    } catch (RuntimeException schedulingFailure) {
                        if (provider != null) {
                            closeStorage(provider);
                        }
                        if (!shuttingDown.get()) {
                            getLogger().severe("Could not schedule SpectreCore startup: "
                                    + schedulingFailure.getMessage());
                        }
                    }
                });
    }

    private void startRuntime() {
        RuntimeComponent coreServices = new RuntimeComponent() {
            @Override
            public String name() {
                return "core-services";
            }

            @Override
            public void start() {
                capabilities = new DefaultCapabilityRegistry();
                content = new ContentRegistry();
                events = new DefaultEventBus((event, failure) ->
                        getLogger().severe("Event listener failed for "
                                + event.getClass().getName() + ": " + failure));
                capabilities.setStatus(
                        NamespacedId.parse("spectre:core.runtime"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:persistence.sqlite"), CapabilityStatus.AVAILABLE);
            }

            @Override
            public void stop() {
                events = null;
                content = null;
                capabilities = null;
            }
        };

        runtime = new SpectreCoreRuntime(List.of(coreServices));
        try {
            runtime.start();
        } catch (RuntimeException failure) {
            getLogger().severe("SpectreCore could not start: " + failure.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getLogger().info("SpectreCore runtime started; SQLite persistence is ready.");
    }

    @Override
    public void onDisable() {
        shuttingDown.set(true);
        if (runtime != null) {
            try {
                runtime.stop();
            } catch (RuntimeException failure) {
                getLogger().severe("SpectreCore shutdown encountered errors: " + failure.getMessage());
            }
        }
        SqliteStorageProvider currentStorage = storage;
        storage = null;
        if (currentStorage != null) {
            currentStorage.closeAsync().whenComplete((ignored, failure) -> {
                if (failure != null) {
                    getLogger().severe("SQLite shutdown failed: " + failure.getMessage());
                }
            });
        }
        getLogger().info("SpectreCore runtime stopped.");
    }

    private void closeStorage(SqliteStorageProvider provider) {
        if (storage == provider) {
            storage = null;
        }
        provider.closeAsync().whenComplete((ignored, failure) -> {
            if (failure != null) {
                getLogger().severe("SQLite shutdown failed: " + failure.getMessage());
            }
        });
    }

    private boolean executeCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("SpectreCore: " + (runtime != null ? runtime.state() : "STARTING"));
            sender.sendMessage("Storage: " + (storage != null ? "SQLITE_READY" : "INITIALIZING"));
            sender.sendMessage("Content generation: " + (content != null ? content.current().generation() : 0));
            sender.sendMessage("Capabilities generation: "
                    + (capabilities != null ? capabilities.snapshot().generation() : 0));
            return true;
        }
        sender.sendMessage("Usage: /" + label + " status");
        return true;
    }
}
