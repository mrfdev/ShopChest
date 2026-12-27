package de.epiceric.shopchest.advertising;

/** Saved owner choices and broadcasts returned from expired or undelivered advertising. */
public record AdvertisingAccount(int credits, boolean allowOffline) {
    public AdvertisingAccount {
        if (credits < 0) throw new IllegalArgumentException("Advertising credits cannot be negative");
    }
}
