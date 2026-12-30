import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.advertising.AdvertisementAudiencePolicy;
import de.epiceric.shopchest.advertising.AdvertisementAudienceSnapshot;
import de.epiceric.shopchest.advertising.AdvertisementRequestStatus;
import de.epiceric.shopchest.advertising.AdvertisementTransition;
import de.epiceric.shopchest.advertising.AdvertisingAccount;
import de.epiceric.shopchest.advertising.AdvertisingLifecyclePolicy;
import de.epiceric.shopchest.advertising.AdvertisingPass;
import de.epiceric.shopchest.advertising.AdvertisingPassTerms;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.external.cmi.CmiAdvertisementAudience;
import de.epiceric.shopchest.sql.JdbcAdvertisingRepository;
import de.epiceric.shopchest.utils.Callback;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Disposable repository/lifecycle checks. No accounts, tokens or worlds from a real server. */
public final class AdvertisingFairnessSmoke extends JavaPlugin {
    private static final UUID OWNER = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6661");
    private static final UUID UNDELIVERED_OWNER = UUID.fromString("00000000-0000-0000-0009-01faeaf66662");
    private static final UUID OLD_PASS_ID = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6663");
    private static final UUID OLD_REQUEST_ID = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6664");
    private static final UUID REDEMPTION = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6665");
    private static final UUID CLAIM_PASS_ID = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6666");
    private static final UUID CLAIM_REQUEST_ID = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6667");
    private static final UUID RECOVERY_OWNER = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6668");
    private static final UUID RECOVERY_PASS_ID = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6669");
    private static final UUID RECOVERY_REQUEST_ID = UUID.fromString("3889816b-32cf-41a0-a009-bda39ced6670");
    private final AdvertisingLifecyclePolicy policy = AdvertisingLifecyclePolicy.standard();
    private ShopChest shops;
    private JdbcAdvertisingRepository repository;
    private Instant now;
    private AdvertisingPass oldPass;
    private AdvertisingPass renewed;
    private boolean oldEnabled;
    private boolean running;
    private int assertions;
    private String mode;

    @Override
    public void onEnable() {
        shops = (ShopChest) Bukkit.getPluginManager().getPlugin("ShopChest");
        repository = shops.getAdvertisingRepository();
        Objects.requireNonNull(getCommand("adfairnesssmoke")).setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof ConsoleCommandSender) || running) return true;
            guarded(() -> {
                require(args.length == 1 && (args[0].equals("seed") || args[0].equals("verify")), "seed or verify required");
                require(Bukkit.getOnlinePlayers().isEmpty(), "Disposable suite has no connected players");
                require(Bukkit.getWorlds().getFirst().getName().equals("stable-fixture"), "Disposable fixture world only");
                mode = args[0];
                now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
                audience();
                // Prevent the scheduled dispatcher from racing intentional historical test records.
                oldEnabled = Config.advertisingEnabled;
                running = true;
                shops.getAdvertisingFeature().stop();
                Config.advertisingEnabled = false;
                if (mode.equals("seed")) initialAccount(); else verifyPersisted();
            });
            return true;
        });
    }

    private void audience() {
        var observed = CmiAdvertisementAudience.capture(shops);
        require(observed.known(), "Actual CMI AFK adapter is available");
        require(observed.onlinePlayers() == 0 && observed.activePlayers() == 0, "Actual empty audience captured");
        var rule = AdvertisementAudiencePolicy.standard();
        require(rule.minimumOnlinePlayers() == 16, "Default online minimum is sixteen");
        require(!rule.canBroadcastTo(observed), "An empty server cannot trigger advertising");
        require(!rule.canBroadcastTo(audience(15, 15)), "Fifteen active players do not meet online minimum");
        require(!rule.canBroadcastTo(audience(16, 7)), "Seven active out of sixteen is insufficient");
        require(rule.canBroadcastTo(audience(16, 8)), "Eight active out of sixteen satisfies half");
        require(!rule.canBroadcastTo(audience(17, 8)), "Odd counts round the active requirement upward");
        require(rule.canBroadcastTo(audience(17, 9)), "Nine active out of seventeen satisfies half");
        require(!rule.canBroadcastFor(OWNER, false, audience(16, 8)), "Absent owner defaults to waiting");
        require(rule.canBroadcastFor(OWNER, true, audience(16, 8)), "Owner's offline consent permits the eligible audience");
        require(!rule.canBroadcastFor(OWNER, true, audience(16, 7)), "Offline consent never bypasses active audience");
        var unknown = new AdvertisementAudienceSnapshot(audience(16, 8).onlinePlayerIds(), 15, 1,
                AdvertisementAudienceSnapshot.Status.UNKNOWN_AFK_STATE);
        require(!rule.canBroadcastFor(OWNER, true, unknown), "Unknown AFK state postpones advertising");
    }

    private AdvertisementAudienceSnapshot audience(int online, int active) {
        Set<UUID> ids = IntStream.range(0, online).mapToObj(index -> new UUID(0, index + 1)).collect(Collectors.toSet());
        return new AdvertisementAudienceSnapshot(ids, active, 0, AdvertisementAudienceSnapshot.Status.READY);
    }

    private void initialAccount() {
        repository.findAccount(OWNER, callback(account -> {
            require(account.equals(new AdvertisingAccount(0, false)), "New account has no credits and offline opt-in is false");
            repository.findPass(OWNER, callback(found -> {
                require(found.isEmpty(), "Seed uses a fresh owner");
                Instant starts = now.minus(Duration.ofDays(8));
                oldPass = new AdvertisingPass(OLD_PASS_ID, OWNER, starts, starts.plus(Duration.ofDays(7)),
                        3, 1, Duration.ofHours(24), starts.plus(Duration.ofDays(1)), null);
                repository.issuePass(oldPass, "adfairness-expired-pass", callback(issued -> {
                    require(issued.equals(oldPass), "Persisted original weekly allowance");
                    AdvertisementTransition queued = policy.submit(oldPass, OLD_REQUEST_ID, starts.plus(Duration.ofDays(2)));
                    repository.saveTransition(queued, callback(ignored -> expireReservation()));
                }));
            }));
        }));
    }

    private void expireReservation() {
        repository.findOpenRequest(OWNER, callback(open -> {
            require(open.isPresent() && open.orElseThrow().id().equals(OLD_REQUEST_ID), "The unused broadcast is reserved in the queue");
            repository.settleExpiredPasses(now, callback(count -> {
                require(count >= 1, "Expired pass settlement ran");
                repository.findAccount(OWNER, callback(account -> {
                    require(account.credits() == 2, "Both unused broadcasts return, including the reservation");
                    require(!account.allowOffline(), "Settlement preserves default owner-online preference");
                    repository.findOpenRequest(OWNER, callback(openAfter -> {
                        require(openAfter.isEmpty(), "Expiry closes the queued request");
                        repository.settleExpiredPasses(now, callback(repeated -> {
                            require(repeated == 0, "Repeating expiry cannot settle the same pass again");
                            repository.findAccount(OWNER, callback(again -> {
                                require(again.credits() == 2, "Repeated expiry cannot mint credits");
                                redeem();
                            }));
                        }));
                    }));
                }));
            }));
        }));
    }

    private void redeem() {
        repository.setAllowOffline(OWNER, true, callback(ignored -> {
            repository.redeemCredits(OWNER, REDEMPTION, 2, now, AdvertisingPassTerms.STANDARD, callback(pass -> {
                renewed = pass;
                require(pass.broadcastLimit() == 2 && pass.broadcastsUsed() == 0, "Only the two paid unused broadcasts renew");
                require(Duration.between(pass.startsAt(), pass.expiresAt()).equals(Duration.ofDays(7)), "Credits start a fresh seven-day window");
                require(pass.startsAt().equals(now), "Fresh window starts at redemption");
                require(pass.lastBroadcastAt().equals(oldPass.lastBroadcastAt()), "Renewal preserves the owner's cooldown history");
                repository.redeemCredits(OWNER, REDEMPTION, 2, now.plusSeconds(1), AdvertisingPassTerms.STANDARD, callback(retry -> {
                    require(retry.equals(renewed), "Same redemption identity returns the original pass");
                    repository.findAccount(OWNER, callback(account -> {
                        require(account.credits() == 0 && account.allowOffline(), "Renewal atomically spends credits and preserves offline consent");
                        claimUndelivered();
                    }));
                }));
            }));
        }));
    }

    private void claimUndelivered() {
        // A separate historical claim tests compensation without broadcasting to any player.
        Instant starts = now.minus(Duration.ofDays(8));
        AdvertisingPass original = policy.issuePass(CLAIM_PASS_ID, UNDELIVERED_OWNER, starts);
        repository.issuePass(original, "adfairness-undelivered-pass", callback(pass -> {
            AdvertisementTransition queued = policy.submit(pass, CLAIM_REQUEST_ID, starts.plusSeconds(1));
            repository.saveTransition(queued, callback(ignored -> {
                Instant at = starts.plusSeconds(2);
                AdvertisementTransition claimed = policy.broadcast(queued.pass(), queued.request(), at);
                repository.commitBroadcast(queued.pass(), queued.request(), claimed, at, at, callback(committed -> {
                    require(Boolean.TRUE.equals(committed), "Synthetic no-emission broadcast claim persisted");
                    repository.creditUndeliveredBroadcast(CLAIM_REQUEST_ID, callback(returned -> {
                        repository.creditUndeliveredBroadcast(CLAIM_REQUEST_ID, callback(duplicate -> {
                            repository.findAccount(UNDELIVERED_OWNER, callback(account -> {
                                require(account.credits() == 3, "One undelivered plus two unused broadcasts are conserved exactly once");
                                require(!account.allowOffline(), "Another owner's preference remains default false");
                                recoverInterrupted();
                            }));
                        }));
                    }));
                }));
            }));
        }));
    }

    private void recoverInterrupted() {
        AdvertisingPass original = policy.issuePass(RECOVERY_PASS_ID, RECOVERY_OWNER, now.minus(Duration.ofDays(1)));
        repository.issuePass(original, "adfairness-interrupted-pass", callback(pass -> {
            AdvertisementTransition queued = policy.submit(pass, RECOVERY_REQUEST_ID, now.minus(Duration.ofMinutes(7)));
            repository.saveTransition(queued, callback(ignored -> {
                Instant at = now.minus(Duration.ofMinutes(6));
                AdvertisementTransition claimed = policy.broadcast(queued.pass(), queued.request(), at);
                repository.commitBroadcast(queued.pass(), queued.request(), claimed, at, at, callback(committed -> {
                    require(Boolean.TRUE.equals(committed), "Interrupted synthetic broadcast claim persisted");
                    repository.findRequest(RECOVERY_REQUEST_ID, callback(request -> {
                        require(request.isPresent() && request.orElseThrow().status() == AdvertisementRequestStatus.CLAIMED,
                                "Unacknowledged delivery remains durably claimed");
                        repository.recoverInterruptedBroadcasts(now, callback(recovered -> {
                            require(recovered >= 1, "Stale unacknowledged delivery is recovered");
                            repository.recoverInterruptedBroadcasts(now, callback(repeated -> {
                                require(repeated == 0, "Repeated recovery cannot compensate a claim twice");
                                verifyPersisted();
                            }));
                        }));
                    }));
                }));
            }));
        }));
    }

    private void verifyPersisted() {
        repository.findAccount(OWNER, callback(account -> {
            require(account.equals(new AdvertisingAccount(0, true)), "Credit debit and offline consent survive storage/restart");
            repository.findPass(OWNER, callback(found -> {
                require(found.isPresent(), "Renewed pass survives storage/restart");
                AdvertisingPass pass = found.orElseThrow();
                require(pass.broadcastLimit() == 2 && pass.broadcastsUsed() == 0 && pass.openRequestId() == null,
                        "Renewed unused-only allowance remains intact");
                require(Duration.between(pass.startsAt(), pass.expiresAt()).equals(Duration.ofDays(7)), "Persisted renewal keeps seven-day duration");
                repository.findOpenRequest(OWNER, callback(open -> {
                    require(open.isEmpty(), "Expired request cannot reappear after restart");
                    repository.creditUndeliveredBroadcast(CLAIM_REQUEST_ID, callback(duplicate -> {
                        repository.findAccount(UNDELIVERED_OWNER, callback(other -> {
                            require(other.equals(new AdvertisingAccount(3, false)), "Undelivered compensation stays one-time across restart");
                            repository.findOpenRequest(UNDELIVERED_OWNER, callback(otherOpen -> {
                                require(otherOpen.isEmpty(), "Claimed request has no queued reservation");
                                repository.findAccount(RECOVERY_OWNER, callback(recovered -> {
                                    require(recovered.equals(new AdvertisingAccount(1, false)),
                                            "Interrupted claim receives exactly one durable credit");
                                    repository.findRequest(RECOVERY_REQUEST_ID, callback(request -> {
                                        require(request.isPresent()
                                                        && request.orElseThrow().status() == AdvertisementRequestStatus.UNDELIVERED,
                                                "Recovered claim cannot be publicly replayed");
                                        finish();
                                    }));
                                }));
                            }));
                        }));
                    }));
                }));
            }));
        }));
    }

    private <T> Callback<T> callback(Consumer<T> action) {
        return new Callback<T>(shops) {
            @Override public void onResult(T result) {
                guarded(() -> {
                    require(Bukkit.isPrimaryThread(), "Repository callback returns to server thread");
                    action.accept(result);
                });
            }
            @Override public void onError(Throwable failure) { fail(failure); }
        };
    }

    private void finish() {
        restore();
        getLogger().info("AD_FAIRNESS_SMOKE_PASS mode=" + mode + " assertions=" + assertions
                + " expiry=exactly-once credits=conserved offline=opt-in persisted=real-repository audience=CMI-and-pure-policy");
    }

    private void restore() {
        if (running) {
            Config.advertisingEnabled = oldEnabled;
            if (isEnabled() && shops.isEnabled()) shops.getAdvertisingFeature().start();
        }
        running = false;
    }

    @Override public void onDisable() { restore(); }

    private void guarded(Runnable action) {
        try { action.run(); } catch (Throwable failure) { fail(failure); }
    }

    private void fail(Throwable failure) {
        restore();
        getLogger().log(java.util.logging.Level.SEVERE, "AD_FAIRNESS_SMOKE_FAIL", failure);
    }

    private void require(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}
