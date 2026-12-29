package de.epiceric.shopchest.sql;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Private, read-only support projection. Never contains the serialized product or recovery operations. */
public record TradeInspection(UUID id, String state, String stage, Instant created, Instant updated, List<String> holds) {
    public TradeInspection {
        if (!state.matches("[A-Z_]{1,16}") || !stage.matches("[A-Za-z0-9_-]{1,40}"))
            throw new IllegalArgumentException("Invalid stored receipt state or stage");
        holds = holds.stream().map(key -> key.matches("shop:[0-9]{1,10}|(?:account|site):[0-9a-f-]{36}")
                ? key : "unrecognized hold").toList();
    }
}
