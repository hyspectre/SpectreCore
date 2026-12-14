import dev.hydev.spectrecore.storage.ClaimJournal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public final class PlayerTransactionJournalSmoke {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("spectrecore-job-claims-");
        Path file = root.resolve("purchases.yml");
        UUID player = UUID.randomUUID();
        String station = "job:" + player;
        ClaimJournal initial = new ClaimJournal(file);
        check(initial.load(), "A missing file starts as an empty journal");
        UUID token = initial.begin(station, player, "JOB_PURCHASE", "minero:novato:50", 1);
        check(token != null && initial.count() == 1, "Claim persisted before payment");
        String otherStation = "job:" + UUID.randomUUID();
        UUID otherToken = initial.begin(otherStation, player, "JOB_PURCHASE", "granjero:novato:50", 1);
        check(otherToken != null && !initial.blocked(otherStation + ":other"),
                "Station lookup is isolated and does not block unrelated stations");

        ClaimJournal reopened = new ClaimJournal(file);
        check(reopened.load() && reopened.blocked(station) && reopened.blocked(otherStation),
                "A restart rebuilds the pending-claim station index");
        check(reopened.begin(station, player, "JOB_PURCHASE", "minero:novato:50", 1) == null,
                "A pending purchase prevents a duplicate for the same player");
        check(reopened.unresolved().getFirst().id().equals(token), "Reconciliation preserves token");
        check(reopened.resolve(token), "An administrator can close an audited claim");
        ClaimJournal cleared = new ClaimJournal(file);
        check(cleared.load() && !cleared.blocked(station) && cleared.blocked(otherStation),
                "Resolving one claim leaves other station claims indexed");
        check(cleared.resolve(otherToken) && !cleared.blocked(otherStation),
                "The station index clears after the final claim is resolved");
        boolean zeroRejected = false;
        boolean oversizedRejected = false;
        boolean missingPlayerRejected = false;
        try { cleared.begin(station, player, "JOB_PURCHASE", "minero:novato:50", 0); }
        catch (IllegalArgumentException expected) { zeroRejected = true; }
        try { cleared.begin(station, player, "JOB_PURCHASE", "minero:novato:50", 1025); }
        catch (IllegalArgumentException expected) { oversizedRejected = true; }
        try { cleared.begin(station, null, "JOB_PURCHASE", "minero:novato:50", 1); }
        catch (IllegalArgumentException expected) { missingPlayerRejected = true; }
        check(zeroRejected && oversizedRejected && missingPlayerRejected,
                "Invalid transaction inputs must be rejected, never silently clamped");
        check(cleared.count() == 0 && cleared.ready(), "Rejected input must not mutate or poison the journal");

        for (String invalid : new String[]{"claims: [", "", "{}", "schema-version: 2\n",
                "schema-version: 1\nclaims: {}\nclaims: {}\n", "schema-version: 1\nclaims: []\n"}) {
            Files.writeString(file, invalid, StandardCharsets.UTF_8);
            ClaimJournal damaged = new ClaimJournal(file);
            check(!damaged.load() && !damaged.ready(), "Corrupt or unrecognized state fails closed");
            check(damaged.begin(station, player, "JOB_PURCHASE", "granjero:novato:50", 1) == null,
                    "Broken storage must not accept a new transaction");
            check(Files.readString(file).equals(invalid), "Fail-closed never overwrites corrupt progress");
        }
        Files.writeString(file, "schema-version: 1\n", StandardCharsets.UTF_8);
        check(new ClaimJournal(file).load(), "Recognized legacy empty journal remains valid");
        System.out.println("PASS PlayerTransactionJournalSmoke: restart, duplicate guard, manual reconciliation and corruption");
    }
}
