package dev.spectrecore.paper;

import dev.spectrecore.api.capability.CapabilityStatus;
import dev.spectrecore.api.activity.ActivityReloadResult;
import dev.spectrecore.api.activity.ActivityService;
import dev.spectrecore.activity.ActivityDefinitionParser;
import dev.spectrecore.activity.ActivityRuntimeService;
import dev.spectrecore.activity.DefaultActivityService;
import dev.spectrecore.api.combat.CombatService;
import dev.spectrecore.api.combat.CombatRuleSet;
import dev.spectrecore.api.combat.StatusEffectService;
import dev.spectrecore.api.production.RecipeReloadResult;
import dev.spectrecore.api.equipment.EquipmentReloadResult;
import dev.spectrecore.api.attribute.AttributeService;
import dev.spectrecore.api.economy.EconomyService;
import dev.spectrecore.adventure.AdventureRuntimeService;
import dev.spectrecore.adventure.QuestDefinitionParser;
import dev.spectrecore.dungeon.DungeonRuntimeService;
import dev.spectrecore.dungeon.DungeonDefinitionParser;
import dev.spectrecore.dungeon.DefaultDungeonService;
import dev.spectrecore.api.adventure.QuestService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.lifecycle.RuntimeComponent;
import dev.spectrecore.api.player.PlayerProfileRepository;
import dev.spectrecore.api.progression.ProgressionService;
import dev.spectrecore.api.progression.ProgressionReloadResult;
import dev.spectrecore.api.adventure.QuestReloadResult;
import dev.spectrecore.api.dungeon.DungeonService;
import dev.spectrecore.api.dungeon.DungeonReloadResult;
import dev.spectrecore.content.ContentRegistry;
import dev.spectrecore.content.pack.ContentDefinitionLoader;
import dev.spectrecore.content.pack.ContentPackDiscovery;
import dev.spectrecore.content.pack.ContentReloadResult;
import dev.spectrecore.content.pack.ContentRuntimeService;
import dev.spectrecore.content.pack.PackDependencyResolver;
import dev.spectrecore.content.pack.PackManifestLoader;
import dev.spectrecore.content.pack.PackVersion;
import dev.spectrecore.events.DefaultEventBus;
import dev.spectrecore.item.ItemDefinitionParser;
import dev.spectrecore.item.ItemReloadResult;
import dev.spectrecore.item.ItemRuntimeService;
import dev.spectrecore.paper.item.PaperItemAdapter;
import dev.spectrecore.paper.dungeon.DungeonProgressListener;
import dev.spectrecore.paper.dungeon.WorldGuardDungeonRegionAdapter;
import dev.spectrecore.paper.adventure.QuestProgressListener;
import dev.spectrecore.paper.resource.PaperResourceListener;
import dev.spectrecore.paper.production.PaperCraftingAdapter;
import dev.spectrecore.paper.player.PlayerProfileManager;
import dev.spectrecore.paper.persistence.PartyStatePersistence;
import dev.spectrecore.paper.persistence.DungeonStatePersistence;
import dev.spectrecore.dungeon.PersistedDungeonRun;
import dev.spectrecore.paper.player.PlayerProfileListener;
import dev.spectrecore.progression.ProgressionDefinitionParser;
import dev.spectrecore.progression.ProgressionRuntimeService;
import dev.spectrecore.resource.ResourceDefinitionParser;
import dev.spectrecore.resource.ResourceRuntimeService;
import dev.spectrecore.api.resource.ResourceReloadResult;
import dev.spectrecore.runtime.capability.DefaultCapabilityRegistry;
import dev.spectrecore.runtime.attribute.DefaultAttributeService;
import dev.spectrecore.combat.DefaultCombatService;
import dev.spectrecore.combat.DefaultStatusEffectService;
import dev.spectrecore.production.ProductionRuntimeService;
import dev.spectrecore.production.RecipeDefinitionParser;
import dev.spectrecore.production.DefaultCraftingService;
import dev.spectrecore.equipment.DefaultEquipmentService;
import dev.spectrecore.equipment.EquipmentDefinitionParser;
import dev.spectrecore.equipment.EquipmentRuntimeService;
import dev.spectrecore.runtime.cooldown.DefaultCooldownService;
import dev.spectrecore.runtime.economy.DefaultEconomyService;
import dev.spectrecore.runtime.lifecycle.SpectreCoreRuntime;
import dev.spectrecore.runtime.loot.DefaultLootService;
import dev.spectrecore.runtime.player.DefaultPlayerProfileRepository;
import dev.spectrecore.runtime.adventure.DefaultQuestService;
import dev.spectrecore.runtime.progression.DefaultProgressionService;
import dev.spectrecore.runtime.transaction.DefaultTransactionExecutor;
import dev.spectrecore.runtime.delivery.PersistentDeliveryQueue;
import dev.spectrecore.social.DefaultPartyService;
import dev.spectrecore.runtime.transaction.TransactionExecutor;
import dev.spectrecore.api.social.PartyService;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.id.PlayerId;
import java.util.UUID;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.random.RandomGenerator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Paper platform entry point. Platform-specific code stays inside this module. */
public final class SpectreCorePlugin extends JavaPlugin {
    private static final NamespacedId CONTENT_CAPABILITY =
            NamespacedId.parse("spectre:content.runtime");
    private static final NamespacedId ITEM_CAPABILITY =
            NamespacedId.parse("spectre:item.catalog");
    private static final NamespacedId RESOURCE_CAPABILITY =
            NamespacedId.parse("spectre:resource.runtime");
    private static final NamespacedId PROGRESSION_CAPABILITY =
            NamespacedId.parse("spectre:progression.tracks");

    private final AtomicBoolean shuttingDown = new AtomicBoolean();
    private final AtomicBoolean contentReloading = new AtomicBoolean();
    private SpectreCoreRuntime runtime;
    private DefaultCapabilityRegistry capabilities;
    private AttributeService attributes;
    private CombatService combat;
    private StatusEffectService statusEffects;
    private ProductionRuntimeService productionRuntime;
    private EquipmentRuntimeService equipmentRuntime;
    private ContentRegistry content;
    private ContentRuntimeService contentRuntime;
    private ItemRuntimeService itemRuntime;
    private ResourceRuntimeService resourceRuntime;
    private ProgressionRuntimeService progressionRuntime;
    private QuestService questService;
    private AdventureRuntimeService adventureRuntime;
    private DefaultDungeonService dungeonRuns;
    private DungeonRuntimeService dungeonRuntime;
    private ActivityService activityService;
    private ActivityRuntimeService activityRuntime;
    private PaperItemAdapter itemAdapter;
    private PaperCraftingAdapter craftingAdapter;
    private PlayerProfileRepository playerProfiles;
    private PlayerProfileManager profileManager;
    private EconomyService economy;
    private NamespacedId defaultCurrency;
    private ProgressionService progression;
    private TransactionExecutor transactions;
    private PersistentDeliveryQueue deliveryQueue;
    private DefaultCooldownService cooldowns;
    private DefaultLootService loot;
    private DefaultEventBus events;
    private DefaultPartyService parties;
    private final AtomicBoolean partyPersistencePending = new AtomicBoolean();
    private final AtomicBoolean dungeonRecoveryStarted = new AtomicBoolean();
    private final AtomicBoolean dungeonRecoveryComplete = new AtomicBoolean();
    private final AtomicBoolean dungeonPersistenceHealthy = new AtomicBoolean();
    private final AtomicBoolean dungeonPersistencePending = new AtomicBoolean();
    private volatile SqliteStorageProvider storage;

    private record ReloadBundle(
            ContentReloadResult content,
            ItemReloadResult items,
            ResourceReloadResult resources,
            ProgressionReloadResult progression,
            RecipeReloadResult recipes,
            EquipmentReloadResult equipment,
            QuestReloadResult quests,
            DungeonReloadResult dungeons,
            ActivityReloadResult activities) {
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            String configuredCurrency = getConfig().getString(
                    "economy.default-currency", "spectre:coin");
            defaultCurrency = NamespacedId.parse(
                    configuredCurrency == null ? "spectre:coin" : configuredCurrency);
        } catch (IllegalArgumentException failure) {
            getLogger().severe("Invalid economy.default-currency setting: " + failure.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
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
                            PartyStatePersistence.load(provider).whenComplete((restoredParties, partyLoadFailure) -> {
                                try {
                                    getServer().getScheduler().runTask(this, () -> {
                                        if (shuttingDown.get()) {
                                            return;
                                        }
                                        if (partyLoadFailure != null) {
                                            getLogger().severe("Party recovery failed; refusing to start: "
                                                    + partyLoadFailure.getMessage());
                                            getServer().getPluginManager().disablePlugin(this);
                                            return;
                                        }
                                        parties = restoredParties;
                                        startRuntime();
                                    });
                                } catch (RuntimeException schedulingFailure) {
                                    getLogger().severe("Could not schedule party recovery: "
                                            + schedulingFailure.getMessage());
                                    getServer().getPluginManager().disablePlugin(this);
                                }
                            });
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
                attributes = new DefaultAttributeService();
                combat = new DefaultCombatService(attributes, CombatRuleSet.defaults());
                statusEffects = new DefaultStatusEffectService();
                transactions = new DefaultTransactionExecutor(storage);
                deliveryQueue = new PersistentDeliveryQueue(storage);
                playerProfiles = new DefaultPlayerProfileRepository(storage);
                profileManager = new PlayerProfileManager(SpectreCorePlugin.this, playerProfiles);
                economy = new DefaultEconomyService(storage, transactions);
                progression = new DefaultProgressionService(storage, transactions);
                progressionRuntime = new ProgressionRuntimeService(
                        new ProgressionDefinitionParser(), progression);
                questService = new DefaultQuestService(storage, transactions);
                adventureRuntime = new AdventureRuntimeService(new QuestDefinitionParser(), questService);
                dungeonRuns = new DefaultDungeonService();
                dungeonRuntime = new DungeonRuntimeService(new DungeonDefinitionParser(), dungeonRuns);
                activityService = new DefaultActivityService();
                activityRuntime = new ActivityRuntimeService(new ActivityDefinitionParser(), activityService);
                cooldowns = new DefaultCooldownService();
                loot = new DefaultLootService();
                contentRuntime = new ContentRuntimeService(
                        new ContentPackDiscovery(new PackManifestLoader()),
                        new PackDependencyResolver(),
                        new ContentDefinitionLoader(),
                        content);
                itemRuntime = new ItemRuntimeService(new ItemDefinitionParser());
                productionRuntime = new ProductionRuntimeService(
                        new RecipeDefinitionParser(), new DefaultCraftingService(), itemRuntime);
                equipmentRuntime = new EquipmentRuntimeService(
                        new EquipmentDefinitionParser(), new DefaultEquipmentService(), itemRuntime);
                resourceRuntime = new ResourceRuntimeService(
                        new ResourceDefinitionParser(), itemRuntime, loot, cooldowns,
                        RandomGenerator::getDefault);
                itemAdapter = new PaperItemAdapter(SpectreCorePlugin.this);
                craftingAdapter = new PaperCraftingAdapter(
                        productionRuntime, itemRuntime, itemAdapter);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:core.runtime"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:persistence.sqlite"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:core.transactions"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:core.attributes"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:combat.damage"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:combat.status_effects"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:production.recipes"), CapabilityStatus.DEGRADED);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:equipment.reforges"), CapabilityStatus.DEGRADED);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:social.parties"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:adventure.quests"), CapabilityStatus.DEGRADED);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:dungeon.runtime"), CapabilityStatus.DEGRADED);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:activity.runtime"), CapabilityStatus.DEGRADED);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:player.profiles"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:economy.ledger"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(PROGRESSION_CAPABILITY, CapabilityStatus.DEGRADED);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:core.cooldowns"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(
                        NamespacedId.parse("spectre:core.loot"), CapabilityStatus.AVAILABLE);
                capabilities.setStatus(CONTENT_CAPABILITY, CapabilityStatus.DEGRADED);
                capabilities.setStatus(ITEM_CAPABILITY, CapabilityStatus.DEGRADED);
                capabilities.setStatus(RESOURCE_CAPABILITY, CapabilityStatus.DEGRADED);
            }

            @Override
            public void stop() {
                events = null;
                parties = null;
                attributes = null;
                combat = null;
                statusEffects = null;
                productionRuntime = null;
                contentRuntime = null;
                itemRuntime = null;
                resourceRuntime = null;
                progressionRuntime = null;
                adventureRuntime = null;
                questService = null;
                dungeonRuntime = null;
                dungeonRuns = null;
                activityRuntime = null;
                activityService = null;
                itemAdapter = null;
                craftingAdapter = null;
                playerProfiles = null;
                economy = null;
                progression = null;
                transactions = null;
                cooldowns = null;
                loot = null;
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
        getServer().getPluginManager().registerEvents(new PlayerProfileListener(profileManager), this);
        getServer().getPluginManager().registerEvents(
                new DungeonProgressListener(parties, dungeonRuns, dungeonRuntime,
                        this::dungeonReadyForMutation, this::persistDungeonMutation), this);
        getServer().getPluginManager().registerEvents(
                new QuestProgressListener(adventureRuntime, questService, failure ->
                        getLogger().severe("Quest progress failed: " + failure.getMessage())), this);
        getServer().getPluginManager().registerEvents(
                new PaperResourceListener(resourceRuntime, itemRuntime, itemAdapter,
                        failure -> getLogger().severe("Resource action failed: " + failure.getMessage()),
                        contentReloading::get), this);
        getLogger().info("SpectreCore runtime started; SQLite persistence and player profiles are ready.");
        reloadContent(null);
    }

    private void reloadContent(CommandSender requester) {
        ContentRuntimeService contentService = contentRuntime;
        ItemRuntimeService itemService = itemRuntime;
        ResourceRuntimeService resourceService = resourceRuntime;
        ProgressionRuntimeService progressionService = progressionRuntime;
        ProductionRuntimeService productionService = productionRuntime;
        EquipmentRuntimeService equipmentService = equipmentRuntime;
        AdventureRuntimeService adventureService = adventureRuntime;
        DungeonRuntimeService dungeonService = dungeonRuntime;
        ActivityRuntimeService activityCatalogService = activityRuntime;
        DefaultCapabilityRegistry capabilityRegistry = capabilities;
        if (contentService == null || itemService == null || resourceService == null
                || progressionService == null || productionService == null
                || equipmentService == null || adventureService == null || dungeonService == null
                || activityCatalogService == null
                || capabilityRegistry == null || shuttingDown.get()) {
            if (requester != null) {
                requester.sendMessage("SpectreCore is not ready yet.");
            }
            return;
        }
        if (!contentReloading.compareAndSet(false, true)) {
            if (requester != null) {
                requester.sendMessage("A content reload is already running.");
            }
            return;
        }

        CompletableFuture.supplyAsync(() -> {
            ContentReloadResult contentResult = contentService.reload(
                    getDataFolder().toPath().resolve("content-packs"),
                    PackVersion.parse("0.1.0"),
                    capabilityRegistry.snapshot());
            ItemReloadResult itemResult = contentResult.successful()
                    ? itemService.reload(contentResult.snapshot()) : null;
            ResourceReloadResult resourceResult = itemResult != null && itemResult.successful()
                    ? resourceService.reload(contentResult.snapshot()) : null;
            ProgressionReloadResult progressionResult = contentResult.successful()
                    ? progressionService.reload(contentResult.snapshot()) : null;
            RecipeReloadResult recipeResult = itemResult != null && itemResult.successful()
                    ? productionService.reload(contentResult.snapshot()) : null;
            EquipmentReloadResult equipmentResult = itemResult != null && itemResult.successful()
                    ? equipmentService.reload(contentResult.snapshot()) : null;
            QuestReloadResult questResult = contentResult.successful()
                    ? adventureService.reload(contentResult.snapshot()) : null;
            DungeonReloadResult dungeonResult = contentResult.successful()
                    ? dungeonService.reload(contentResult.snapshot()) : null;
            ActivityReloadResult activityResult = contentResult.successful()
                    ? activityCatalogService.reload(contentResult.snapshot()) : null;
            return new ReloadBundle(contentResult, itemResult, resourceResult, progressionResult,
                    recipeResult, equipmentResult, questResult, dungeonResult, activityResult);
        }).whenComplete((bundle, failure) -> {
            contentReloading.set(false);
            if (shuttingDown.get()) {
                return;
            }
            try {
                getServer().getScheduler().runTask(this, () -> {
                    if (shuttingDown.get()) {
                        return;
                    }
                    if (failure != null) {
                        capabilityRegistry.setStatus(CONTENT_CAPABILITY, CapabilityStatus.DEGRADED);
                        Throwable cause = failure instanceof CompletionException
                                && failure.getCause() != null ? failure.getCause() : failure;
                        getLogger().severe("Content reload failed: " + cause.getMessage());
                        if (requester != null) {
                            requester.sendMessage("Content reload failed; previous content remains active.");
                        }
                        return;
                    }

                    ContentReloadResult contentResult = bundle.content();
                    capabilityRegistry.setStatus(CONTENT_CAPABILITY,
                            contentResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                    if (!contentResult.successful()) {
                        contentResult.errors().forEach(error -> getLogger().warning(error));
                        if (requester != null) {
                            requester.sendMessage("Content reload rejected; previous content remains active.");
                        }
                        return;
                    }

                    ItemReloadResult itemResult = bundle.items();
                    capabilityRegistry.setStatus(ITEM_CAPABILITY,
                            itemResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                    if (!itemResult.successful()) {
                        itemResult.errors().forEach(error -> getLogger().warning("Item catalog: " + error));
                        capabilityRegistry.setStatus(RESOURCE_CAPABILITY, CapabilityStatus.DEGRADED);
                    }

                    ResourceReloadResult resourceResult = bundle.resources();
                    if (resourceResult != null) {
                        capabilityRegistry.setStatus(RESOURCE_CAPABILITY,
                                resourceResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                        if (!resourceResult.successful()) {
                            resourceResult.errors().forEach(error ->
                                    getLogger().warning("Resource engine: " + error));
                        }
                    }

                    ProgressionReloadResult progressionResult = bundle.progression();
                    capabilityRegistry.setStatus(PROGRESSION_CAPABILITY,
                            progressionResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                    if (!progressionResult.successful()) {
                        progressionResult.errors().forEach(error ->
                                getLogger().warning("Progression engine: " + error));
                    }

                    RecipeReloadResult recipeResult = bundle.recipes();
                    if (recipeResult == null) {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:production.recipes"), CapabilityStatus.DEGRADED);
                    } else {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:production.recipes"),
                                recipeResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                        if (!recipeResult.successful()) {
                            recipeResult.errors().forEach(error ->
                                    getLogger().warning("Production engine: " + error));
                        }
                    }

                    int resourceCount = resourceRuntime.snapshot().definitions().size();
                    int progressionCount = progressionRuntime.snapshot().tracks().size();
                    int recipeCount = productionRuntime.snapshot().recipes().size();
                    EquipmentReloadResult equipmentResult = bundle.equipment();
                    if (equipmentResult == null) {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:equipment.reforges"), CapabilityStatus.DEGRADED);
                    } else {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:equipment.reforges"),
                                equipmentResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                        if (!equipmentResult.successful()) {
                            equipmentResult.errors().forEach(error ->
                                    getLogger().warning("Equipment engine: " + error));
                        }
                    }
                    int reforgeCount = equipmentRuntime.snapshot().reforges().size();
                    QuestReloadResult questResult = bundle.quests();
                    if (questResult == null) {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:adventure.quests"), CapabilityStatus.DEGRADED);
                    } else {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:adventure.quests"),
                                questResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                        if (!questResult.successful()) {
                            questResult.errors().forEach(error ->
                                    getLogger().warning("Adventure engine: " + error));
                        }
                    }
                    int questCount = adventureRuntime.snapshot().quests().size();
                    DungeonReloadResult dungeonResult = bundle.dungeons();
                    if (dungeonResult == null) {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:dungeon.runtime"), CapabilityStatus.DEGRADED);
                    } else {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:dungeon.runtime"), CapabilityStatus.DEGRADED);
                        if (!dungeonResult.successful()) {
                            dungeonResult.errors().forEach(error ->
                                    getLogger().warning("Dungeon engine: " + error));
                        } else if (dungeonRecoveryStarted.compareAndSet(false, true)) {
                            DungeonStatePersistence.load(storage).whenComplete((savedRuns, recoveryFailure) -> {
                                if (recoveryFailure != null) {
                                    getLogger().severe("Dungeon recovery failed; dungeon operations remain disabled: "
                                            + recoveryFailure.getMessage());
                                    return;
                                }
                                try {
                                    getServer().getScheduler().runTask(this, () -> {
                                        if (shuttingDown.get()) {
                                            return;
                                        }
                                        try {
                                            List<PersistedDungeonRun> partyCompatibleRuns = savedRuns.stream()
                                                    .filter(this::matchesPersistedDungeonParty).toList();
                                            int restored = dungeonRuns.restoreActiveRuns(partyCompatibleRuns,
                                                    id -> dungeonRuntime.find(id));
                                            DungeonStatePersistence.save(storage, dungeonRuns.persistedActiveRuns())
                                                    .whenComplete((ignored, pruneFailure) -> {
                                                        if (pruneFailure != null) {
                                                            getLogger().severe("Could not commit recovered dungeon state: "
                                                                    + pruneFailure.getMessage());
                                                            return;
                                                        }
                                                        dungeonPersistenceHealthy.set(true);
                                                        dungeonRecoveryComplete.set(true);
                                                        capabilityRegistry.setStatus(
                                                                NamespacedId.parse("spectre:dungeon.runtime"),
                                                                CapabilityStatus.AVAILABLE);
                                                        getLogger().info("Recovered " + restored
                                                                + " active dungeon runs.");
                                                    });
                                        } catch (RuntimeException invalidState) {
                                            getLogger().severe("Dungeon recovery rejected persisted state: "
                                                    + invalidState.getMessage());
                                        }
                                    });
                                } catch (RuntimeException schedulingFailure) {
                                    getLogger().severe("Could not schedule dungeon recovery: "
                                            + schedulingFailure.getMessage());
                                }
                            });
                        }
                    }
                    int dungeonCount = dungeonRuntime.snapshot().dungeons().size();
                    ActivityReloadResult activityResult = bundle.activities();
                    if (activityResult == null) {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:activity.runtime"), CapabilityStatus.DEGRADED);
                    } else {
                        capabilityRegistry.setStatus(
                                NamespacedId.parse("spectre:activity.runtime"),
                                activityResult.successful() ? CapabilityStatus.AVAILABLE : CapabilityStatus.DEGRADED);
                        if (!activityResult.successful()) {
                            activityResult.errors().forEach(error ->
                                    getLogger().warning("Activity engine: " + error));
                        }
                    }
                    int activityCount = activityRuntime.snapshot().activities().size();
                    getLogger().info("Loaded " + contentResult.loadedPacks().size()
                            + " content packs; content generation " + contentResult.snapshot().generation()
                            + ", item definitions " + itemResult.snapshot().definitions().size()
                            + ", resource definitions " + resourceCount
                            + ", progression tracks " + progressionCount
                            + ", recipes " + recipeCount
                            + ", reforges " + reforgeCount
                            + ", quests " + questCount
                            + ", dungeons " + dungeonCount
                            + ", activities " + activityCount + ".");
                    if (requester != null) {
                        requester.sendMessage("Content reloaded: " + contentResult.loadedPacks().size()
                                + " packs; " + itemResult.snapshot().definitions().size()
                                + " items; " + resourceCount + " resources; "
                                + progressionCount + " progression tracks; "
                                + recipeCount + " recipes; " + reforgeCount + " reforges; "
                                + questCount + " quests; " + dungeonCount
                                + " dungeons; " + activityCount + " activities.");
                    }
                });
            } catch (RuntimeException schedulingFailure) {
                if (!shuttingDown.get()) {
                    getLogger().severe("Could not schedule content reload result: "
                            + schedulingFailure.getMessage());
                }
            }
        });
    }

    private void backupDatabase(CommandSender sender) {
        SqliteStorageProvider currentStorage = storage;
        if (currentStorage == null || shuttingDown.get()) {
            sender.sendMessage("Storage is unavailable; database backup could not start.");
            return;
        }
        String filename = "spectrecore-" + System.currentTimeMillis()
                + "-" + UUID.randomUUID() + ".db";
        java.nio.file.Path destination = getDataFolder().toPath()
                .resolve("backups").resolve(filename);
        currentStorage.backup(destination).whenComplete((backup, failure) ->
                scheduleMessage(() -> sender.sendMessage(failure == null
                        ? "Database backup created: " + getDataFolder().toPath().relativize(backup)
                        : "Database backup failed: " + failure.getMessage())));
    }

    private void giveItem(CommandSender sender, String[] args) {
        if (args.length < 3 || args.length > 4) {
            sender.sendMessage("Usage: /spectrecore give <player> <item-id> [amount]");
            return;
        }
        Player target = getServer().getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("Player is not online.");
            return;
        }
        NamespacedId itemId;
        try {
            itemId = NamespacedId.parse(args[2]);
        } catch (IllegalArgumentException failure) {
            sender.sendMessage("Invalid item ID.");
            return;
        }
        var definition = itemRuntime == null ? null : itemRuntime.find(itemId).orElse(null);
        if (definition == null) {
            sender.sendMessage("Unknown item definition: " + itemId);
            return;
        }
        int amount = 1;
        if (args.length == 4) {
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException failure) {
                sender.sendMessage("Amount must be a number.");
                return;
            }
        }
        if (amount < 1 || amount > definition.maxStackSize()) {
            sender.sendMessage("Amount must be between 1 and " + definition.maxStackSize() + ".");
            return;
        }
        try {
            ItemStack stack = itemAdapter.toBukkit(
                    dev.spectrecore.api.item.ItemInstance.stack(itemId, amount), definition);
            var leftovers = target.getInventory().addItem(stack);
            leftovers.values().forEach(leftover ->
                    target.getWorld().dropItemNaturally(target.getLocation(), leftover));
            sender.sendMessage("Gave " + amount + "x " + itemId + " to " + target.getName() + ".");
        } catch (IllegalArgumentException failure) {
            sender.sendMessage("Could not create item: " + failure.getMessage());
        }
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
        PlayerProfileManager currentProfiles = profileManager;
        profileManager = null;
        SqliteStorageProvider currentStorage = storage;
        storage = null;
        CompletionStage<Void> profileFlush = currentProfiles == null
                ? CompletableFuture.completedFuture(null) : currentProfiles.flush();
        try {
            profileFlush.toCompletableFuture().get(30, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            getLogger().severe("Interrupted while flushing player profiles during shutdown.");
        } catch (ExecutionException | TimeoutException failure) {
            getLogger().severe("Player profile flush did not finish cleanly: " + failure.getMessage());
        }
        if (currentStorage != null) {
            try {
                currentStorage.closeAsync().toCompletableFuture().get(15, TimeUnit.SECONDS);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                getLogger().severe("Interrupted while closing SQLite during shutdown.");
            } catch (ExecutionException | TimeoutException failure) {
                getLogger().severe("SQLite did not close cleanly: " + failure.getMessage());
            }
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
        if (args.length >= 1 && args[0].equalsIgnoreCase("craft")) {
            craftCommand(sender, args);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("party")) {
            partyCommand(sender, args);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("dungeon")) {
            dungeonCommand(sender, args);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("quest")) {
            questCommand(sender, args);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("progression")) {
            progressionCommand(sender, args);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("money")) {
            moneyCommand(sender, args);
            return true;
        }
        if ((args.length == 1 && (args[0].equalsIgnoreCase("status")
                || args[0].equalsIgnoreCase("reload") || args[0].equalsIgnoreCase("backup")))
                || (args.length >= 1 && args[0].equalsIgnoreCase("give"))) {
            if (!sender.hasPermission("spectrecore.admin")) {
                sender.sendMessage("You do not have permission to use this command.");
                return true;
            }
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("SpectreCore: " + (runtime != null ? runtime.state() : "STARTING"));
            sender.sendMessage("Storage: " + (storage != null ? "SQLITE_READY" : "INITIALIZING"));
            sender.sendMessage("Transactions: " + (transactions != null ? "READY" : "INITIALIZING"));
            sender.sendMessage("Social parties: " + (parties != null ? "READY" : "INITIALIZING"));
            sender.sendMessage("Attributes: " + (attributes != null ? "READY" : "INITIALIZING"));
            sender.sendMessage("Combat: " + (combat != null ? "READY" : "INITIALIZING"));
            sender.sendMessage("Status effects: " + (statusEffects != null ? "READY" : "INITIALIZING"));
            sender.sendMessage("Recipes: "
                    + (productionRuntime != null ? productionRuntime.snapshot().recipes().size() : 0));
            sender.sendMessage("Reforges: "
                    + (equipmentRuntime != null ? equipmentRuntime.snapshot().reforges().size() : 0));
            sender.sendMessage("Quests: "
                    + (adventureRuntime != null ? adventureRuntime.snapshot().quests().size() : 0));
            sender.sendMessage("Dungeons: "
                    + (dungeonRuntime != null ? dungeonRuntime.snapshot().dungeons().size() : 0));
            sender.sendMessage("Activities: "
                    + (activityRuntime != null ? activityRuntime.snapshot().activities().size() : 0));
            sender.sendMessage("Profiles: " + (playerProfiles != null ? "READY" : "INITIALIZING"));
            sender.sendMessage("Loaded profiles: " + (profileManager != null ? profileManager.loadedCount() : 0));
            sender.sendMessage("Economy: " + (economy != null ? "READY" : "INITIALIZING"));
            sender.sendMessage("Progression tracks: "
                    + (progressionRuntime != null ? progressionRuntime.snapshot().tracks().size() : 0));
            sender.sendMessage("Content generation: " + (content != null ? content.current().generation() : 0));
            sender.sendMessage("Item definitions: "
                    + (itemRuntime != null ? itemRuntime.snapshot().definitions().size() : 0));
            sender.sendMessage("Resource definitions: "
                    + (resourceRuntime != null ? resourceRuntime.snapshot().definitions().size() : 0));
            sender.sendMessage("Capabilities generation: "
                    + (capabilities != null ? capabilities.snapshot().generation() : 0));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadContent(sender);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("backup")) {
            backupDatabase(sender);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("give")) {
            giveItem(sender, args);
            return true;
        }
        sender.sendMessage("Usage: /" + label
                + " <status|reload|backup|give|craft|party|dungeon|quest|progression|money>");
        return true;
    }

    private void craftCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return;
        }
        if (craftingAdapter == null || productionRuntime == null) {
            sender.sendMessage("The production service is not ready.");
            return;
        }
        if (contentReloading.get()) {
            sender.sendMessage("Content is reloading; try crafting again in a moment.");
            return;
        }
        if (args.length < 2 || args.length > 3) {
            sender.sendMessage("Usage: /spectrecore craft <recipe-id> [crafts]");
            return;
        }
        NamespacedId recipeId;
        try {
            recipeId = NamespacedId.parse(args[1]);
        } catch (IllegalArgumentException failure) {
            sender.sendMessage("Invalid recipe ID.");
            return;
        }
        int crafts = 1;
        if (args.length == 3) {
            try {
                crafts = Integer.parseInt(args[2]);
            } catch (NumberFormatException failure) {
                sender.sendMessage("Craft count must be a number.");
                return;
            }
        }
        var plan = craftingAdapter.craft(player, recipeId, crafts);
        sender.sendMessage(plan.status() == dev.spectrecore.api.production.CraftingPlanStatus.SUCCESS
                ? "Crafted " + crafts + "x " + recipeId + "."
                : "Crafting failed: " + plan.detail());
    }

    private void partyCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return;
        }
        DefaultPartyService service = parties;
        if (service == null) {
            sender.sendMessage("The party service is not ready.");
            return;
        }
        if (partyPersistencePending.get()) {
            sender.sendMessage("Party data is being saved. Try again in a moment.");
            return;
        }
        PlayerId playerId = new PlayerId(player.getUniqueId());
        if (args.length < 2) {
            sender.sendMessage("Usage: /spectrecore party <create|invite|accept|invites|leave|disband>");
            return;
        }
        switch (args[1].toLowerCase(java.util.Locale.ROOT)) {
            case "create" -> {
                var before = service.backupState();
                var result = service.create(playerId);
                if (result.status() != dev.spectrecore.api.social.PartyOperationStatus.SUCCESS) {
                    sender.sendMessage("Could not create party: " + result.status());
                    return;
                }
                persistPartyMutation(service, before, sender,
                        "Party created. Invite players with /spectrecore party invite <player>.");
            }
            case "invite" -> {
                if (args.length != 3) {
                    sender.sendMessage("Usage: /spectrecore party invite <player>");
                    return;
                }
                Player target = getServer().getPlayerExact(args[2]);
                if (target == null) {
                    sender.sendMessage("That player is not online.");
                    return;
                }
                var result = service.invite(playerId, new PlayerId(target.getUniqueId()));
                sender.sendMessage(result.status() == dev.spectrecore.api.social.PartyOperationStatus.SUCCESS
                        ? "Party invitation sent to " + target.getName() + "."
                        : "Could not invite player: " + result.status());
            }
            case "invites" -> {
                var invites = service.invites(playerId);
                if (invites.isEmpty()) {
                    sender.sendMessage("You have no active party invitations.");
                    return;
                }
                sender.sendMessage("Active party invitations:");
                invites.forEach(invite -> sender.sendMessage(
                        invite.partyId().value() + " — expires in "
                                + invite.remaining().toSeconds() + "s. Accept with /spectrecore party accept <id>."));
            }
            case "accept" -> {
                if (args.length != 3) {
                    sender.sendMessage("Usage: /spectrecore party accept <party-id>");
                    return;
                }
                try {
                    PartyId targetPartyId = new PartyId(UUID.fromString(args[2]));
                    if (dungeonRuns != null && dungeonRuns.activeRunForParty(targetPartyId).isPresent()) {
                        sender.sendMessage("You cannot join a party while it has an active dungeon run.");
                        return;
                    }
                    var before = service.backupState();
                    var result = service.accept(playerId, targetPartyId);
                    if (result.status() != dev.spectrecore.api.social.PartyOperationStatus.SUCCESS) {
                        sender.sendMessage("Could not join party: " + result.status());
                        return;
                    }
                    persistPartyMutation(service, before, sender, "You joined the party.");
                } catch (IllegalArgumentException failure) {
                    sender.sendMessage("Invalid party ID.");
                }
            }
            case "leave" -> {
                var currentParty = service.partyOf(playerId);
                if (currentParty.isPresent() && dungeonRuns != null
                        && dungeonRuns.activeRunForParty(currentParty.orElseThrow().id()).isPresent()) {
                    sender.sendMessage("You cannot leave a party during an active dungeon run.");
                    return;
                }
                var before = service.backupState();
                var result = service.leave(playerId);
                if (result.status() != dev.spectrecore.api.social.PartyOperationStatus.SUCCESS) {
                    sender.sendMessage("Could not leave party: " + result.status());
                    return;
                }
                persistPartyMutation(service, before, sender, "You left the party.");
            }
            case "disband" -> {
                var currentParty = service.partyOf(playerId);
                if (currentParty.isPresent() && dungeonRuns != null
                        && dungeonRuns.activeRunForParty(currentParty.orElseThrow().id()).isPresent()) {
                    sender.sendMessage("You cannot disband a party during an active dungeon run.");
                    return;
                }
                var before = service.backupState();
                var result = service.disband(playerId);
                if (result.status() != dev.spectrecore.api.social.PartyOperationStatus.SUCCESS) {
                    sender.sendMessage("Could not disband party: " + result.status());
                    return;
                }
                persistPartyMutation(service, before, sender, "Party disbanded.");
            }
            default -> sender.sendMessage(
                    "Usage: /spectrecore party <create|invite|accept|invites|leave|disband>");
        }
    }

    private void persistPartyMutation(
            DefaultPartyService service,
            dev.spectrecore.social.PartyServiceState before,
            CommandSender sender,
            String successMessage) {
        if (!partyPersistencePending.compareAndSet(false, true)) {
            service.restoreState(before);
            sender.sendMessage("Party data is busy; the operation was cancelled.");
            return;
        }
        CompletionStage<Void> save = storage == null
                ? CompletableFuture.failedFuture(new IllegalStateException("Party storage is unavailable"))
                : PartyStatePersistence.save(storage, service);
        save.whenComplete((ignored, failure) -> {
            if (failure != null) {
                service.restoreState(before);
            }
            partyPersistencePending.set(false);
            scheduleMessage(() -> sender.sendMessage(failure == null
                    ? successMessage
                    : "Party operation was rolled back because storage failed: " + failure.getMessage()));
        });
    }

    private void moneyCommand(CommandSender sender, String[] args) {
        if (economy == null || defaultCurrency == null) {
            sender.sendMessage("The economy service is not ready.");
            return;
        }
        if (args.length == 2 && args[1].equalsIgnoreCase("balance")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Console usage: /spectrecore money balance <player>");
                return;
            }
            showBalance(sender, new PlayerId(player.getUniqueId()));
            return;
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("balance")) {
            if (!sender.hasPermission("spectrecore.admin")) {
                sender.sendMessage("You do not have permission to inspect another player's balance.");
                return;
            }
            Player target = getServer().getPlayerExact(args[2]);
            if (target == null) {
                sender.sendMessage("That player is not online.");
                return;
            }
            showBalance(sender, new PlayerId(target.getUniqueId()));
            return;
        }
        if (args.length == 4 && args[1].equalsIgnoreCase("pay")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Only players can transfer currency.");
                return;
            }
            Player target = getServer().getPlayerExact(args[2]);
            if (target == null) {
                sender.sendMessage("That player is not online.");
                return;
            }
            long amount = parseCurrencyAmount(sender, args[3]);
            if (amount < 1) {
                return;
            }
            PlayerId source = new PlayerId(player.getUniqueId());
            PlayerId destination = new PlayerId(target.getUniqueId());
            economy.transfer(source, destination, defaultCurrency, amount,
                    dev.spectrecore.api.id.TransactionId.create()).whenComplete((result, failure) -> {
                scheduleMessage(() -> {
                    if (failure != null) {
                        sender.sendMessage("Transfer failed: " + failure.getMessage());
                    } else if (result.status() == dev.spectrecore.api.economy.TransferStatus.APPLIED) {
                        sender.sendMessage("Sent " + amount + " " + defaultCurrency + " to " + target.getName()
                                + ". Balance: " + result.senderBalance().amount());
                        target.sendMessage("Received " + amount + " " + defaultCurrency + " from "
                                + player.getName() + ". Balance: " + result.recipientBalance().amount());
                    } else {
                        sender.sendMessage("Transfer not completed: " + result.status());
                    }
                });
            });
            return;
        }
        if ((args.length == 4) && (args[1].equalsIgnoreCase("give")
                || args[1].equalsIgnoreCase("take"))) {
            if (!sender.hasPermission("spectrecore.admin")) {
                sender.sendMessage("You do not have permission to modify player balances.");
                return;
            }
            Player target = getServer().getPlayerExact(args[2]);
            if (target == null) {
                sender.sendMessage("That player is not online.");
                return;
            }
            long amount = parseCurrencyAmount(sender, args[3]);
            if (amount < 1) {
                return;
            }
            PlayerId targetId = new PlayerId(target.getUniqueId());
            var operation = args[1].equalsIgnoreCase("give")
                    ? economy.deposit(targetId, defaultCurrency, amount,
                            dev.spectrecore.api.id.TransactionId.create())
                    : economy.withdraw(targetId, defaultCurrency, amount,
                            dev.spectrecore.api.id.TransactionId.create());
            operation.whenComplete((result, failure) -> scheduleMessage(() -> {
                if (failure != null) {
                    sender.sendMessage("Economy operation failed: " + failure.getMessage());
                } else {
                    sender.sendMessage("Economy result: " + result.status()
                            + "; balance " + result.balance().amount() + " " + defaultCurrency + ".");
                    target.sendMessage("Your balance is now "
                            + result.balance().amount() + " " + defaultCurrency + ".");
                }
            }));
            return;
        }
        sender.sendMessage("Usage: /spectrecore money <balance [player]|pay <player> <amount>"
                + "|give <player> <amount>|take <player> <amount>>");
    }

    private long parseCurrencyAmount(CommandSender sender, String text) {
        try {
            long amount = Long.parseLong(text);
            if (amount < 1 || amount > 1_000_000_000_000L) {
                sender.sendMessage("Amount must be between 1 and 1000000000000.");
                return -1;
            }
            return amount;
        } catch (NumberFormatException failure) {
            sender.sendMessage("Amount must be a whole number.");
            return -1;
        }
    }

    private void showBalance(CommandSender sender, PlayerId playerId) {
        economy.balance(playerId, defaultCurrency).whenComplete((balance, failure) ->
                scheduleMessage(() -> {
                    if (failure != null) {
                        sender.sendMessage("Could not load balance: " + failure.getMessage());
                    } else {
                        sender.sendMessage("Balance: " + balance.amount() + " " + defaultCurrency + ".");
                    }
                }));
    }

    private void scheduleMessage(Runnable action) {
        try {
            getServer().getScheduler().runTask(this, () -> {
                if (!shuttingDown.get()) {
                    action.run();
                }
            });
        } catch (RuntimeException failure) {
            if (!shuttingDown.get()) {
                getLogger().warning("Could not schedule economy result: " + failure.getMessage());
            }
        }
    }

    private void progressionCommand(CommandSender sender, String[] args) {
        if (progression == null || progressionRuntime == null) {
            sender.sendMessage("The progression service is not ready.");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("grant")) {
            if (!sender.hasPermission("spectrecore.admin")) {
                sender.sendMessage("You do not have permission to grant experience.");
                return;
            }
            if (args.length != 5) {
                sender.sendMessage("Usage: /spectrecore progression grant <player> <track-id> <xp>");
                return;
            }
            Player target = getServer().getPlayerExact(args[2]);
            if (target == null) {
                sender.sendMessage("That player is not online.");
                return;
            }
            NamespacedId trackId;
            long experience;
            try {
                trackId = NamespacedId.parse(args[3]);
                experience = Long.parseLong(args[4]);
            } catch (IllegalArgumentException failure) {
                sender.sendMessage("Invalid track ID or experience amount.");
                return;
            }
            var track = progressionRuntime.find(trackId).orElse(null);
            if (track == null || experience < 1 || experience > 1_000_000_000_000L) {
                sender.sendMessage("Unknown track or experience amount outside supported bounds.");
                return;
            }
            progression.grant(new PlayerId(target.getUniqueId()), track,
                    experience, dev.spectrecore.api.id.TransactionId.create())
                    .whenComplete((result, failure) -> {
                        try {
                            getServer().getScheduler().runTask(this, () -> {
                                if (failure != null) {
                                    sender.sendMessage("Experience grant failed: " + failure.getMessage());
                                } else {
                                    sender.sendMessage("Granted " + experience + " XP in " + trackId
                                            + " to " + target.getName() + ".");
                                    target.sendMessage("You gained " + experience + " XP in " + trackId + ".");
                                }
                            });
                        } catch (RuntimeException schedulingFailure) {
                            getLogger().warning("Could not schedule progression grant result: "
                                    + schedulingFailure.getMessage());
                        }
                    });
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Usage: /spectrecore progression <track-id>");
            return;
        }
        if (args.length != 2) {
            sender.sendMessage("Usage: /spectrecore progression <track-id>");
            return;
        }
        NamespacedId trackId;
        try {
            trackId = NamespacedId.parse(args[1]);
        } catch (IllegalArgumentException failure) {
            sender.sendMessage("Invalid progression track ID.");
            return;
        }
        var track = progressionRuntime.find(trackId).orElse(null);
        if (track == null) {
            sender.sendMessage("Unknown progression track: " + trackId);
            return;
        }
        progression.state(new PlayerId(player.getUniqueId()), track).whenComplete((snapshot, failure) -> {
            try {
                getServer().getScheduler().runTask(this, () -> {
                    if (failure != null) {
                        player.sendMessage("Could not load progression: " + failure.getMessage());
                        return;
                    }
                    player.sendMessage("Progression: " + trackId);
                    player.sendMessage("Level: " + snapshot.level());
                    player.sendMessage("Experience: " + snapshot.experience());
                    player.sendMessage("XP to next level: "
                            + track.experienceToNextLevel(snapshot.experience()));
                });
            } catch (RuntimeException schedulingFailure) {
                getLogger().warning("Could not schedule progression state result: "
                        + schedulingFailure.getMessage());
            }
        });
    }

    private void questCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return;
        }
        if (questService == null || adventureRuntime == null) {
            sender.sendMessage("The quest service is not ready.");
            return;
        }
        PlayerId playerId = new PlayerId(player.getUniqueId());
        if (args.length == 2 && args[1].equalsIgnoreCase("list")) {
            var definitions = adventureRuntime.snapshot().quests().values();
            if (definitions.isEmpty()) {
                sender.sendMessage("No quests are currently configured.");
                return;
            }
            sender.sendMessage("Quest progress:");
            for (var quest : definitions) {
                questService.state(playerId, quest).whenComplete((snapshot, failure) -> {
                    try {
                        getServer().getScheduler().runTask(this, () -> {
                            if (failure != null) {
                                player.sendMessage("Could not load " + quest.id() + ": "
                                        + failure.getMessage());
                            } else {
                                player.sendMessage(quest.id() + " — "
                                        + (snapshot.completed() ? "completed" : "in progress"));
                            }
                        });
                    } catch (RuntimeException schedulingFailure) {
                        getLogger().warning("Could not schedule quest list result: "
                                + schedulingFailure.getMessage());
                    }
                });
            }
            return;
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("show")) {
            NamespacedId questId;
            try {
                questId = NamespacedId.parse(args[2]);
            } catch (IllegalArgumentException failure) {
                sender.sendMessage("Invalid quest ID.");
                return;
            }
            var quest = adventureRuntime.find(questId).orElse(null);
            if (quest == null) {
                sender.sendMessage("Unknown quest: " + questId);
                return;
            }
            questService.state(playerId, quest).whenComplete((snapshot, failure) -> {
                try {
                    getServer().getScheduler().runTask(this, () -> {
                        if (failure != null) {
                            player.sendMessage("Could not load quest progress: " + failure.getMessage());
                            return;
                        }
                        player.sendMessage("Quest: " + quest.id()
                                + (snapshot.completed() ? " — completed" : ""));
                        quest.objectives().forEach(objective -> player.sendMessage(
                                objective.id() + ": "
                                        + snapshot.progress().getOrDefault(objective.id(), 0L)
                                        + "/" + objective.requiredAmount()));
                    });
                } catch (RuntimeException schedulingFailure) {
                    getLogger().warning("Could not schedule quest progress result: "
                            + schedulingFailure.getMessage());
                }
            });
            return;
        }
        sender.sendMessage("Usage: /spectrecore quest <list|show <quest-id>>");
    }

    private boolean matchesPersistedDungeonParty(PersistedDungeonRun saved) {
        if (parties == null) {
            return false;
        }
        var run = saved.snapshot();
        var party = parties.partyOf(run.members().getFirst());
        if (party.isEmpty()) {
            return false;
        }
        var snapshot = party.orElseThrow();
        return snapshot.id().equals(run.partyId())
                && snapshot.members().equals(run.members())
                && run.members().stream().allMatch(member ->
                        parties.partyOf(member).map(candidate -> candidate.id().equals(run.partyId())).orElse(false));
    }

    private boolean dungeonReadyForMutation() {
        return dungeonRecoveryComplete.get() && dungeonPersistenceHealthy.get()
                && !dungeonPersistencePending.get() && !partyPersistencePending.get();
    }

    private java.util.concurrent.CompletionStage<Void> persistDungeonMutation(
            List<PersistedDungeonRun> before) {
        DefaultDungeonService service = dungeonRuns;
        if (service == null || storage == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Dungeon storage is unavailable"));
        }
        if (!dungeonPersistencePending.compareAndSet(false, true)) {
            service.restoreActiveRuns(before, id -> dungeonRuntime == null
                    ? java.util.Optional.empty() : dungeonRuntime.find(id));
            return CompletableFuture.failedFuture(new IllegalStateException("Another dungeon save is pending"));
        }
        return DungeonStatePersistence.save(storage, service.persistedActiveRuns()).whenComplete((ignored, failure) -> {
            dungeonPersistencePending.set(false);
            if (failure != null) {
                try {
                    service.restoreActiveRuns(before, id -> dungeonRuntime == null
                            ? java.util.Optional.empty() : dungeonRuntime.find(id));
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                dungeonPersistenceHealthy.set(false);
                if (capabilities != null) {
                    capabilities.setStatus(NamespacedId.parse("spectre:dungeon.runtime"), CapabilityStatus.DEGRADED);
                }
                getLogger().severe("Dungeon persistence failed; further dungeon operations are disabled: "
                        + failure.getMessage());
            }
        });
    }

    private void dungeonCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return;
        }
        if (parties == null || dungeonRuntime == null || dungeonRuns == null
                || !dungeonRecoveryComplete.get() || !dungeonPersistenceHealthy.get()
                || dungeonPersistencePending.get() || partyPersistencePending.get()) {
            sender.sendMessage("Dungeon services are recovering or storage is unavailable.");
            return;
        }
        var party = parties.partyOf(new PlayerId(player.getUniqueId()));
        if (party.isEmpty()) {
            sender.sendMessage("You must be in a party to use dungeons.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("Usage: /spectrecore dungeon <start <dungeon-id>|status|extract>");
            return;
        }
        switch (args[1].toLowerCase(java.util.Locale.ROOT)) {
            case "start" -> {
                if (args.length != 3) {
                    sender.sendMessage("Usage: /spectrecore dungeon start <dungeon-id>");
                    return;
                }
                try {
                    NamespacedId dungeonId = NamespacedId.parse(args[2]);
                    var definition = dungeonRuntime.find(dungeonId).orElse(null);
                    if (definition == null) {
                        sender.sendMessage("Unknown dungeon: " + dungeonId);
                        return;
                    }
                    if (!WorldGuardDungeonRegionAdapter.exists(definition.region())) {
                        sender.sendMessage("The configured WorldGuard region is unavailable for this dungeon.");
                        return;
                    }
                    for (var memberId : party.orElseThrow().members()) {
                        Player member = getServer().getPlayer(memberId.value());
                        if (member == null
                                || !WorldGuardDungeonRegionAdapter.contains(member, definition.region())) {
                            sender.sendMessage(
                                    "Every party member must be online and inside the configured dungeon region.");
                            return;
                        }
                    }
                    List<PersistedDungeonRun> before = dungeonRuns.persistedActiveRuns();
                    var result = dungeonRuntime.start(dungeonId, party.orElseThrow());
                    if (result.status() != dev.spectrecore.api.dungeon.DungeonOperationStatus.SUCCESS) {
                        sender.sendMessage("Could not start dungeon: " + result.status());
                        return;
                    }
                    persistDungeonMutation(before).whenComplete((ignored, saveFailure) -> scheduleMessage(() ->
                            sender.sendMessage(saveFailure == null
                                    ? "Dungeon run started: " + result.run().orElseThrow().id().value()
                                    : "Dungeon start rolled back because storage failed.")));
                } catch (IllegalArgumentException failure) {
                    sender.sendMessage("Invalid dungeon ID.");
                }
            }
            case "status" -> {
                var run = dungeonRuns.activeRunForParty(party.orElseThrow().id());
                if (run.isEmpty()) {
                    sender.sendMessage("Your party has no active dungeon run.");
                    return;
                }
                var snapshot = run.orElseThrow();
                sender.sendMessage("Dungeon: " + snapshot.dungeonId());
                sender.sendMessage("Run: " + snapshot.id().value());
                sender.sendMessage("Stage: " + (snapshot.stageIndex() + 1));
                sender.sendMessage("Time remaining: " + snapshot.remaining().toSeconds() + "s");
                sender.sendMessage("Objective progress: " + snapshot.objectiveProgress());
            }
            case "extract" -> {
                var run = dungeonRuns.activeRunForParty(party.orElseThrow().id());
                if (run.isEmpty()) {
                    sender.sendMessage("Your party has no active dungeon run.");
                    return;
                }
                List<PersistedDungeonRun> before = dungeonRuns.persistedActiveRuns();
                var result = dungeonRuns.extract(run.orElseThrow().id());
                if (result.status() != dev.spectrecore.api.dungeon.DungeonOperationStatus.SUCCESS) {
                    sender.sendMessage("Dungeon extraction: " + result.status());
                    return;
                }
                persistDungeonMutation(before).whenComplete((ignored, saveFailure) -> scheduleMessage(() ->
                        sender.sendMessage(saveFailure == null
                                ? "Dungeon extraction: SUCCESS"
                                : "Dungeon extraction rolled back because storage failed.")));
            }
            default -> sender.sendMessage(
                    "Usage: /spectrecore dungeon <start <dungeon-id>|status|extract>");
        }
    }
}
