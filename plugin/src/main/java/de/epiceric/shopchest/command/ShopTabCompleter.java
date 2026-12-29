package de.epiceric.shopchest.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.catalog.PublicShopCandidate;
import de.epiceric.shopchest.catalog.ShopSearchRequest;
import de.epiceric.shopchest.catalog.RuntimeCatalogueEntry;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.config.ConfigEdit;
import de.epiceric.shopchest.storefront.FeaturedListingChoices;
import de.epiceric.shopchest.utils.Permissions;

class ShopTabCompleter implements TabCompleter {
    private static final List<String> PROFILE_SUBCOMMANDS = List.of(
            "set", "clear", "featured", "display", "shops", "shopowner");

    private ShopChest plugin;

    ShopTabCompleter(ShopChest plugin) {
        this.plugin = plugin;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase(Config.mainCommandName)) {

            List<String> createSubCommands = Arrays.asList("admin");
            List<String> editFields = Arrays.asList("amount", "buy", "sell", "holograms");
            List<String> editHologramOrientations =
                    Arrays.asList("reset", "faceme", "north", "south", "east", "west");
            List<String> debugSections =
                    Arrays.asList("status", "commands", "permissions", "placeholders");
            List<String> configSubCommands = Arrays.asList("add", "remove", "set");
            List<String> infoSubCommands = Arrays.asList("shop");
            if (args.length >= 2 && args[0].equalsIgnoreCase("search")) {
                if (!sender.hasPermission(Permissions.SEARCH)) return List.of();
                var options = new ArrayList<>(searchOptions(args));
                String input = args[args.length - 1];
                boolean selling = args[1].equalsIgnoreCase("sell");
                if (!input.isBlank() && !input.contains(":") && plugin.getPublicCatalogue().isReady()
                        && (args.length == 2 || args.length == 3 && (selling || args[1].equalsIgnoreCase("buy")))) {
                    plugin.getPublicCatalogue().suggestMaterials(input, 6, selling)
                            .forEach(material -> options.add(material.canonicalKey()));
                }
                return options;
            }
            if (args.length >= 2 && args[0].equalsIgnoreCase("config")) {
                if (!sender.hasPermission(Permissions.CONFIG)) return List.of();
                if (args.length == 2) return filterCompletions(configSubCommands, args[1]);
                List<String> keys = ConfigEdit.properties(plugin.getConfig(), args[1]);
                if (args.length == 3) return filterCompletions(keys, args[2]);
                if (args.length != 4 || !keys.contains(args[2])) return List.of();
                if (args[1].equalsIgnoreCase("remove")) {
                    return filterCompletions(plugin.getConfig().getStringList(args[2]), args[3]);
                }
                if (args[2].startsWith("towny-shop-plots.")) return filterCompletions(ConfigEdit.TOWNY_PLOTS, args[3]);
                if (args[2].equals("areashop-remove-shops")) return filterCompletions(ConfigEdit.AREA_EVENTS, args[3]);
                if (args[2].equals("hologram-text-alignment")) {
                    return filterCompletions(List.of("LEFT", "CENTER", "RIGHT"), args[3]);
                }
                if (args[2].equals("storefront-discovery.location-scope")) {
                    return filterCompletions(List.of("MARKETPLACE", "GLOBAL"), args[3]);
                }
                if (plugin.getConfig().isBoolean(args[2])) return filterCompletions(List.of("true", "false"), args[3]);
                return List.of();
            }
            List<String> playerNames = Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());

            if (args.length >= 3 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("audit")) {
                if (!sender.hasPermission(Permissions.ADMIN_AUDIT) || args.length > 9) return List.of();
                var options = new ArrayList<>(List.of("world:", "owner:", "product:stone", "age:7d", "age:newer-7d",
                        "age:unknown", "state:ready", "state:review", "state:attention", "state:unchecked",
                        "state:unavailable", "state:stale", "state:blocked", "state:missing", "state:invalid"));
                if (args.length == 3) {
                    options.add("all");
                    options.addAll(playerNames);
                }
                playerNames.forEach(name -> options.add("owner:" + name));
                return filterCompletions(options, args[args.length - 1]);
            }

            ArrayList<String> returnCompletions = new ArrayList<>();

            if (args.length == 2) {
                if (args[0].equalsIgnoreCase("menu")) {
                    return filterCompletions(List.of("dashboard", "attention"), args[1]);
                }
                if (args[0].equalsIgnoreCase("admin")) {
                    final List<String> adminCommands = new ArrayList<>();
                    if (sender.hasPermission(Permissions.ADMIN_RECENT)) adminCommands.add("recent");
                    if (sender.hasPermission(Permissions.ADMIN_TRADE)) adminCommands.add("trade");
                    if (sender.hasPermission(Permissions.ADMIN_LIST)) {
                        adminCommands.add("list");
                    }
                    if (sender.hasPermission(Permissions.ADMIN_AUDIT)) {
                        adminCommands.add("audit");
                    }
                    if (sender.hasPermission(Permissions.ADMIN_DEBUG)) {
                        adminCommands.add("debug");
                    }
                    if (sender.hasPermission(Permissions.ADMIN_STOREFRONT)) {
                        adminCommands.add("storefront");
                    }
                    if (sender.hasPermission(Permissions.ADMIN_ADVERTISE)) {
                        adminCommands.add("advertise");
                    }
                    if (sender.hasPermission(Permissions.ADMIN_EXPORT)) {
                        adminCommands.add("export");
                    }
                    return filterCompletions(adminCommands, args[1]);
                } else if (args[0].equalsIgnoreCase("profile")) {
                    return profileSubcommandCompletions(args[1]);
                } else if (args[0].equalsIgnoreCase("advertise")) {
                    return filterCompletions(
                            Arrays.asList("pass", "credits", "status", "cancel", "offline"), args[1]);
                } else if (args[0].equalsIgnoreCase("edit")) {
                    return filterCompletions(editFields, args[1]);
                } else if (args[0].equalsIgnoreCase("debug")
                        && sender.hasPermission(Permissions.ADMIN_DEBUG)) {
                    return filterCompletions(debugSections, args[1]);
                } else if (args[0].equals("info")) {
                    if (!args[1].equals("")) {
                        for (String s : infoSubCommands) {
                            if (s.startsWith(args[1])) {
                                returnCompletions.add(s);
                            }
                        }

                        return returnCompletions;
                    } else {
                        return infoSubCommands;
                    }
                } else if (args[0].equals("removeall")) {
                    if (!args[1].equals("")) {
                        for (String name : playerNames) {
                            if (name.startsWith(args[1])) {
                                returnCompletions.add(name);
                            }
                        }

                        return returnCompletions;
                    } else {
                        return playerNames;
                    }
                }
            } else if (args.length == 3) {
                if (args[0].equalsIgnoreCase("edit")
                        && args[1].equalsIgnoreCase("holograms")) {
                    return filterCompletions(editHologramOrientations, args[2]);
                } else if (args[0].equalsIgnoreCase("advertise")
                        && args[1].equalsIgnoreCase("offline")
                        && sender.hasPermission(Permissions.ADVERTISE)) {
                    return filterCompletions(List.of("on", "off"), args[2]);
                } else if (args[0].equalsIgnoreCase("admin")
                        && (args[1].equalsIgnoreCase("list") && sender.hasPermission(Permissions.ADMIN_LIST)
                        || args[1].equalsIgnoreCase("recent") && sender.hasPermission(Permissions.ADMIN_RECENT))) {
                    return filterCompletions(playerNames, args[2]);
                } else if (args[0].equalsIgnoreCase("admin")
                        && args[1].equalsIgnoreCase("advertise")
                        && sender.hasPermission(Permissions.ADMIN_ADVERTISE)) {
                    return filterCompletions(List.of("currency"), args[2]);
                } else if (args[0].equalsIgnoreCase("admin")
                        && args[1].equalsIgnoreCase("storefront")
                        && sender.hasPermission(Permissions.ADMIN_STOREFRONT)) {
                    return filterCompletions(playerNames, args[2]);
                } else if (args[0].equalsIgnoreCase("admin")
                        && args[1].equalsIgnoreCase("export")
                        && sender.hasPermission(Permissions.ADMIN_EXPORT)) {
                    return filterCompletions(List.of("marketplace"), args[2]);
                } else if (args[0].equalsIgnoreCase("profile")
                        && args[1].equalsIgnoreCase("shopowner")) {
                    return profileShopOwnerCompletions(playerNames, args[2]);
                } else if (args[0].equalsIgnoreCase("profile")
                        && (args[1].equalsIgnoreCase("set")
                        || args[1].equalsIgnoreCase("clear"))) {
                    return filterCompletions(
                            Arrays.asList("name", "advertisement", "description", "location"),
                            args[2]);
                } else if (args[0].equalsIgnoreCase("profile")
                        && args[1].equalsIgnoreCase("featured")) {
                    return filterCompletions(Arrays.asList("add", "remove", "primary", "clear"), args[2]);
                } else if (args[0].equalsIgnoreCase("profile")
                        && args[1].equalsIgnoreCase("display")) {
                    return filterCompletions(
                            Arrays.asList("create", "remove", "status"), args[2]);
                } else if (args[0].equalsIgnoreCase("profile")
                        && !args[1].equalsIgnoreCase("shops")) {
                    return filterCompletions(List.of("shops"), args[2]);
                }
            } else if (args.length == 4) {
                if (args[0].equalsIgnoreCase("profile")
                        && args[1].equalsIgnoreCase("shopowner")) {
                    return filterCompletions(List.of("shops"), args[3]);
                } else if (args[0].equalsIgnoreCase("profile")
                        && args[1].equalsIgnoreCase("featured")
                        && args[2].equalsIgnoreCase("add")
                        && sender instanceof Player player
                        && sender.hasPermission(Permissions.PROFILE)) {
                    return featuredShopIdCompletions(
                            player.getUniqueId(),
                            plugin.getPublicCatalogue()
                                    .ownerEntries(player.getUniqueId()).stream()
                                    .map(RuntimeCatalogueEntry::candidate)
                                    .toList(),
                            args[3]);
                } else if (args[0].equalsIgnoreCase("admin")
                        && args[1].equalsIgnoreCase("advertise")
                        && args[2].equalsIgnoreCase("currency")
                        && sender.hasPermission(Permissions.ADMIN_ADVERTISE)) {
                    return filterCompletions(Arrays.asList("status", "capture", "clear"), args[3]);
                } else if (args[0].equalsIgnoreCase("admin")
                        && args[1].equalsIgnoreCase("storefront")
                        && sender.hasPermission(Permissions.ADMIN_STOREFRONT)) {
                    return filterCompletions(
                            Arrays.asList(
                                    "hide", "show", "suspend", "unsuspend", "clear", "display"),
                            args[3]);
                }
            } else if (args.length == 5) {
                if (args[0].equalsIgnoreCase("admin")
                        && args[1].equalsIgnoreCase("storefront")
                        && args[3].equalsIgnoreCase("display")
                        && sender.hasPermission(Permissions.ADMIN_STOREFRONT)) {
                    return filterCompletions(List.of("remove"), args[4]);
                } else if (args[0].equals("create")) {
                    if (!args[4].equals("")) {
                        for (String s : createSubCommands) {
                            if (s.startsWith(args[4])) {
                                returnCompletions.add(s);
                            }
                        }

                        return returnCompletions;
                    } else {
                        return createSubCommands;
                    }
                }
            }
        }

        return new ArrayList<>();
    }

    static List<String> featuredShopIdCompletions(
            UUID ownerId,
            List<PublicShopCandidate> candidates,
            String input
    ) {
        final List<String> eligibleShopIds = FeaturedListingChoices
                .eligibleShopIds(ownerId, candidates)
                .stream()
                .map(String::valueOf)
                .toList();
        return filterCompletions(eligibleShopIds, input);
    }

    static List<String> profileSubcommandCompletions(String input) {
        return filterCompletions(PROFILE_SUBCOMMANDS, input);
    }

    static List<String> profileShopOwnerCompletions(
            List<String> playerNames,
            String input
    ) {
        return filterCompletions(playerNames, input);
    }

    static List<String> searchOptions(String[] args) {
        int start = args[1].equalsIgnoreCase("sell") || args[1].equalsIgnoreCase("buy") ? 2 : 1;
        var options = new ArrayList<String>();
        if (args.length <= start + 1) {
            if (args.length == 2) options.addAll(List.of("buy", "sell"));
            options.add("held");
            for (var category : ShopSearchRequest.Category.values()) options.add(category.key());
        } else if (!args[start].equalsIgnoreCase("held")) {
            var filters = Arrays.stream(args, start + 1, args.length - 1)
                    .map(s -> s.toLowerCase(Locale.ROOT)).toList();
            if (filters.stream().noneMatch(s -> s.startsWith("enchant:"))) options.add("enchant:mending");
            if (filters.stream().noneMatch(s -> s.startsWith("effect:"))) options.add("effect:speed");
            else if (filters.stream().noneMatch(s -> s.startsWith("duration:"))) options.add("duration:60");
        }
        return filterCompletions(options, args[args.length - 1]);
    }

    private static List<String> filterCompletions(List<String> candidates, String input) {
        final String prefix = input.toLowerCase(Locale.ROOT);
        return candidates.stream()
                .filter(candidate -> candidate.toLowerCase(Locale.ROOT).startsWith(prefix))
                .collect(Collectors.toList());
    }
}
