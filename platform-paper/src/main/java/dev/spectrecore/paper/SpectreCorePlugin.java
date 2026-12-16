package dev.spectrecore.paper;

import dev.spectrecore.api.capability.CapabilityStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.lifecycle.RuntimeComponent;
import dev.spectrecore.content.ContentRegistry;
import dev.spectrecore.events.DefaultEventBus;
import dev.spectrecore.runtime.capability.DefaultCapabilityRegistry;
import dev.spectrecore.runtime.lifecycle.SpectreCoreRuntime;
import java.util.List;
import java.util.Objects;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** Paper platform entry point. Platform-specific code stays inside this module. */
public final class SpectreCorePlugin extends JavaPlugin {
    private SpectreCoreRuntime runtime;
    private DefaultCapabilityRegistry capabilities;
    private ContentRegistry content;
    private DefaultEventBus events;

    @Override
    public void onEnable() {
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

        Objects.requireNonNull(getCommand("spectrecore"), "spectrecore command")
                .setExecutor(this::executeCommand);
        getLogger().info("SpectreCore runtime started.");
    }

    @Override
    public void onDisable() {
        if (runtime == null) {
            return;
        }
        try {
            runtime.stop();
        } catch (RuntimeException failure) {
            getLogger().severe("SpectreCore shutdown encountered errors: " + failure.getMessage());
        }
        getLogger().info("SpectreCore runtime stopped.");
    }

    private boolean executeCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("SpectreCore: " + (runtime != null ? runtime.state() : "NOT_STARTED"));
            sender.sendMessage("Content generation: " + (content != null ? content.current().generation() : 0));
            sender.sendMessage("Capabilities generation: "
                    + (capabilities != null ? capabilities.snapshot().generation() : 0));
            return true;
        }
        sender.sendMessage("Usage: /" + label + " status");
        return true;
    }
}
