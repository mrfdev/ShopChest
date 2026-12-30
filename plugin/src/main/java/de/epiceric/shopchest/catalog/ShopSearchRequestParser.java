package de.epiceric.shopchest.catalog;

import de.epiceric.shopchest.catalog.ShopSearchRequest.Category;
import de.epiceric.shopchest.catalog.ShopSearchRequest.Criterion;
import de.epiceric.shopchest.catalog.ShopSearchRequest.Direction;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** Only explicit tokens change the default exact-material Customer-Buy Offer search. */
public final class ShopSearchRequestParser {
    private static final Pattern POSITIVE_INTEGER = Pattern.compile("[1-9][0-9]{0,9}");
    private final MaterialKeyResolver resolver;

    public ShopSearchRequestParser(MaterialKeyResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver, "resolver");
    }

    public Optional<ShopSearchRequest> parse(List<String> arguments) {
        if (arguments == null || arguments.isEmpty() || arguments.size() > 24
                || arguments.stream().anyMatch(arg -> arg == null || arg.isBlank() || arg.length() > 128)) {
            return Optional.empty();
        }
        boolean sell = arguments.getFirst().equalsIgnoreCase("sell");
        var direction = sell ? Direction.SELL : Direction.BUY;
        int start = sell || arguments.getFirst().equalsIgnoreCase("buy") ? 1 : 0;
        if (arguments.size() <= start) return Optional.empty();
        var terms = arguments.subList(start, arguments.size());

        // Resolve the complete name first, e.g. music disc 5.
        var whole = resolver.resolve(String.join(" ", terms));
        if (whole.isPresent()) {
            return Optional.of(new ShopSearchRequest(whole.get(), direction, null, false, null, null, 0, 1, false));
        }
        try {
            boolean paginating = terms.size() > 1 && POSITIVE_INTEGER.matcher(terms.getLast()).matches();
            int page = paginating ? Integer.parseInt(terms.getLast()) : 1;
            if (paginating) terms = terms.subList(0, terms.size() - 1);

            Criterion enchant = null, effect = null;
            int seconds = 0;
            int productEnd = 1;
            while (productEnd < terms.size() && !terms.get(productEnd).contains(":")) productEnd++;
            for (String token : terms.subList(productEnd, terms.size())) {
                String[] parts = token.toLowerCase(Locale.ROOT).split(":", -1);
                if (parts.length < 2 || parts.length > 3) return Optional.empty();
                int level = parts.length == 3 ? positive(parts[2]) : 0;
                if (parts[0].equals("enchant") && enchant == null) enchant = new Criterion(parts[1], level);
                else if (parts[0].equals("effect") && effect == null) effect = new Criterion(parts[1], level);
                else if (parts[0].equals("duration") && seconds == 0 && parts.length == 2) seconds = positive(parts[1]);
                else return Optional.empty();
            }
            String target = String.join(" ", terms.subList(0, productEnd)).toLowerCase(Locale.ROOT);
            boolean held = target.equals("held");
            Category category = target.startsWith("category:")
                    ? Category.valueOf(target.substring("category:".length()).toUpperCase(Locale.ROOT)) : null;
            ResolvedMaterial material = held || category != null ? null : resolver.resolve(target).orElse(null);
            return Optional.of(new ShopSearchRequest(material, direction, category, held,
                    enchant, effect, seconds, page, paginating));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    private static int positive(String token) {
        if (!POSITIVE_INTEGER.matcher(token).matches()) throw new IllegalArgumentException("Expected a positive number");
        return Integer.parseInt(token);
    }
}
