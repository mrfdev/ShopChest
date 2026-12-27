package de.epiceric.shopchest.advertising;

public enum AdvertisementRequestStatus {
    QUEUED(true),
    CANCELLED(false),
    CLAIMED(false),
    BROADCAST(false),
    EXPIRED(false),
    UNDELIVERED(false);

    private final boolean open;

    AdvertisementRequestStatus(boolean open) {
        this.open = open;
    }

    public boolean isOpen() {
        return open;
    }
}
