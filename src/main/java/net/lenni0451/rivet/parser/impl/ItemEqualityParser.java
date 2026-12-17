package net.lenni0451.rivet.parser.impl;

import net.lenni0451.rivet.component.container.DynamicListContainer;
import net.lenni0451.rivet.parser.StringParser;

import javax.annotation.Nullable;
import java.util.Locale;

public final class ItemEqualityParser implements StringParser<DynamicListContainer.ItemEquality<?>> {

    @Nullable
    @Override
    public DynamicListContainer.ItemEquality<?> parse(final String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "identity" -> DynamicListContainer.ItemEquality.IDENTITY;
            case "equals" -> DynamicListContainer.ItemEquality.EQUALS;
            default -> null;
        };
    }

    @Nullable
    @Override
    public String toString(final DynamicListContainer.ItemEquality<?> value) {
        if (value == DynamicListContainer.ItemEquality.IDENTITY) return "identity";
        if (value == DynamicListContainer.ItemEquality.EQUALS) return "equals";
        return null;
    }

}
