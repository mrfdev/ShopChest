package de.epiceric.shopchest.diagnostics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Cache identity and canonical navigation parameters for one dry-run snapshot. */
public record ShopAuditFilter(UUID ownerUuid, String world, String product, String state, String age) {
    private static final Set<String> KEYS = Set.of("owner", "world", "product", "state", "age");
    private static final Set<String> STATES = Set.of("all", "ready", "attention", "review", "unchecked",
            "unavailable", "blocked", "stale", "invalid", "missing");

    public record Request(ShopAuditFilter filter, int page, boolean explicitPage) {}

    public static Request parse(List<String> terms, Function<String, UUID> ownerResolver) {
        if (terms.size() > 7) throw new IllegalArgumentException("Too many filters");
        int page = 1;
        boolean paged = terms.size() > 1 && terms.getLast().matches("[0-9]+");
        if (paged) {
            page = Integer.parseInt(terms.getLast());
            if (page < 1) throw new IllegalArgumentException("Expected a positive page number");
            terms = terms.subList(0, terms.size() - 1);
        }
        var values = new HashMap<String, String>();
        for (int i = 0; i < terms.size(); i++) {
            String term = terms.get(i);
            int separator = term.indexOf(':');
            if (i == 0 && (term.equalsIgnoreCase("all") || term.equals("*"))) continue;
            if (separator < 0 && i != 0) throw new IllegalArgumentException("Expected a filter");
            String key = separator < 0 ? "owner" : term.substring(0, separator).toLowerCase(Locale.ROOT);
            String value = term.substring(separator + 1);
            if (!KEYS.contains(key) || value.isBlank() || value.length() > 128
                    || values.putIfAbsent(key, value) != null) throw new IllegalArgumentException("Invalid filter");
        }
        UUID owner = null;
        if (values.containsKey("owner")) {
            owner = ownerResolver.apply(values.get("owner"));
            if (owner == null) throw new IllegalArgumentException("No unique local owner. Use a server UUID.");
        }
        String world = values.getOrDefault("world", "").toLowerCase(Locale.ROOT);
        String product = values.getOrDefault("product", "").toLowerCase(Locale.ROOT);
        if (product.startsWith("minecraft:")) product = product.substring(10);
        String state = values.getOrDefault("state", "").toLowerCase(Locale.ROOT);
        String age = values.getOrDefault("age", "").toLowerCase(Locale.ROOT);
        if (values.containsKey("world") && !world.matches("[a-z0-9_.-]{1,128}")
                || values.containsKey("product") && !product.matches("[a-z0-9_]{1,96}")
                || !age.isEmpty() && !age.matches("unknown|(?:newer-)?[1-9][0-9]{0,4}d"))
            throw new IllegalArgumentException("Invalid world, product or age");
        if (!state.isEmpty() && !STATES.contains(state)) ShopAuditIssue.valueOf(state.toUpperCase(Locale.ROOT));
        return new Request(new ShopAuditFilter(owner, world, product, state, age), page, paged);
    }

    public String pageSelector() {
        var tokens = new ArrayList<String>();
        tokens.add(ownerUuid == null ? "all" : ownerUuid.toString());
        if (!world.isEmpty()) tokens.add("world:" + world);
        if (!product.isEmpty()) tokens.add("product:" + product);
        if (!state.isEmpty()) tokens.add("state:" + state);
        if (!age.isEmpty()) tokens.add("age:" + age);
        return String.join(" ", tokens);
    }

    /** Retain the original issue-only row list for a bare or owner-only audit. */
    public boolean reviewOnly() {
        return world.isEmpty() && product.isEmpty() && state.isEmpty() && age.isEmpty();
    }

    public boolean matches(ShopAuditFinding finding) {
        var record = finding.record();
        if (ownerUuid != null && !ownerUuid.toString().equalsIgnoreCase(record.vendor())) return false;
        if (!world.isEmpty() && !world.equalsIgnoreCase(record.world())) return false;
        if (!product.isEmpty() && !product.equals(finding.material())) return false;
        if (!age.isEmpty() && !matchesAge(finding.ageDays())) return false;
        var issues = finding.issues();
        return switch (state) {
            case "", "all" -> true;
            case "ready" -> finding.healthy();
            case "review" -> finding.needsReview();
            case "attention" -> finding.needsAttention();
            case "unchecked" -> finding.unchecked();
            case "unavailable" -> finding.inspection() == ShopAuditFinding.Inspection.UNAVAILABLE;
            case "blocked" -> issues.contains(ShopAuditIssue.BLOCKED_DISPLAY);
            case "stale" -> issues.contains(ShopAuditIssue.CONFLICTING_RECORD)
                    || issues.contains(ShopAuditIssue.INACTIVE_RECORD) || issues.contains(ShopAuditIssue.SHADOWED_RECORD);
            case "invalid" -> issues.stream().anyMatch(issue -> issue.name().startsWith("INVALID_"));
            case "missing" -> issues.contains(ShopAuditIssue.MISSING_CONTAINER)
                    || issues.contains(ShopAuditIssue.WORLD_UNAVAILABLE);
            default -> issues.contains(ShopAuditIssue.valueOf(state.toUpperCase(Locale.ROOT)));
        };
    }

    private boolean matchesAge(Long days) {
        if (age.equals("unknown")) return days == null;
        if (days == null) return false;
        boolean newer = age.startsWith("newer-");
        int minimum = Integer.parseInt(age.substring(newer ? 6 : 0, age.length() - 1));
        return newer ? days < minimum : days >= minimum;
    }
}
