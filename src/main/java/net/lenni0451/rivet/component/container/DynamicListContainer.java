package net.lenni0451.rivet.component.container;

import net.lenni0451.rivet.component.Component;
import net.lenni0451.rivet.dragdrop.DropMarkerStrategy;
import net.lenni0451.rivet.layout.Layout;
import net.lenni0451.rivet.math.Size;

import java.util.*;
import java.util.function.*;

public class DynamicListContainer<E> extends ReorderableContainer {

    private final Supplier<List<E>> listSupplier;
    private final Function<E, Component> componentFactory;
    private final List<E> lastSeenList = new ArrayList<>();

    private final IdentityHashMap<Component, Integer> orderMap = new IdentityHashMap<>();
    private final Comparator<Component> orderComparator = Comparator.comparingInt(c -> this.orderMap.getOrDefault(c, 0));

    private ItemEquality<? super E> itemEquality = ItemEquality.IDENTITY;
    private Map<Object, Component> componentCache = new IdentityHashMap<>();
    private boolean internalChange = false;
    private boolean childrenDirty = false;

    public DynamicListContainer(final Layout layout, final List<E> list, final Function<E, Component> componentFactory) {
        this(layout, null, obj -> false, () -> list, componentFactory);
    }

    public DynamicListContainer(final Layout layout, final Supplier<List<E>> listSupplier, final Function<E, Component> componentFactory) {
        this(layout, null, obj -> false, listSupplier, componentFactory);
    }

    public DynamicListContainer(final Layout layout, final DropMarkerStrategy strategy, final Predicate<Object> dropFilter, final List<E> list, final Function<E, Component> componentFactory) {
        this(layout, strategy, dropFilter, () -> list, componentFactory);
    }

    public DynamicListContainer(final Layout layout, final DropMarkerStrategy strategy, final Predicate<Object> dropFilter, final Supplier<List<E>> listSupplier, final Function<E, Component> componentFactory) {
        super(layout, strategy, dropFilter);
        this.listSupplier = listSupplier;
        this.componentFactory = componentFactory;
        this.frameListener().add(() -> {
            List<E> currentList = this.listSupplier.get();
            if (this.childrenDirty || !this.isSame(currentList, this.lastSeenList)) {
                this.invalidateLayout();
            }
        });
        this.childChangedListener().add(() -> {
            if (!this.internalChange) {
                this.childrenDirty = true;
            }
        });
    }

    public final ItemEquality<? super E> itemEquality() {
        return this.itemEquality;
    }

    public final DynamicListContainer<E> itemEquality(final ItemEquality<? super E> itemEquality) {
        if (this.itemEquality == itemEquality) {
            return this;
        }
        boolean wasCustom = this.isCustomEquality();
        this.itemEquality = itemEquality;
        Map<Object, Component> newCache = this.createCacheMap(this.componentCache.size());
        for (Map.Entry<Object, Component> entry : this.componentCache.entrySet()) {
            E item = wasCustom ? ((ItemKey<E>) entry.getKey()).item : (E) entry.getKey();
            newCache.put(this.toCacheKey(item), entry.getValue());
        }
        this.componentCache = newCache;
        this.childrenDirty = true;
        this.invalidateLayout();
        return this;
    }

    public final DynamicListContainer<E> recreate(final E item) {
        Object key = this.toCacheKey(item);
        Component oldComponent = this.componentCache.remove(key);
        if (oldComponent != null) {
            this.internalChange = true;
            try {
                this.remove(oldComponent);
                Integer index = this.orderMap.remove(oldComponent);
                Component newComponent = this.componentFactory.apply(item);
                this.componentCache.put(key, newComponent);
                this.add(newComponent);
                if (index != null) {
                    this.orderMap.put(newComponent, index);
                }
                this.sort(this.orderComparator);
            } finally {
                this.internalChange = false;
            }
        }
        return this;
    }

    @Override
    protected Size idealSizeInternal(final Size constraints) {
        this.syncChildrenIfNeeded();
        return super.idealSizeInternal(constraints);
    }

    @Override
    protected void layoutInternal(final Size size) {
        this.syncChildrenIfNeeded();
        super.layoutInternal(size);
    }

    private void syncChildrenIfNeeded() {
        List<E> currentList = this.listSupplier.get();
        if (this.childrenDirty || !this.isSame(currentList, this.lastSeenList)) {
            this.syncChildren(currentList);
        }
    }

    private boolean isSame(final List<E> a, final List<E> b) {
        if (a.size() != b.size()) return false;
        if (this.itemEquality == ItemEquality.IDENTITY) {
            for (int i = 0; i < a.size(); i++) {
                if (a.get(i) != b.get(i)) return false;
            }
            return true;
        }
        if (this.itemEquality == ItemEquality.EQUALS) {
            for (int i = 0; i < a.size(); i++) {
                if (!Objects.equals(a.get(i), b.get(i))) return false;
            }
            return true;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!this.itemEquality.areEqual(a.get(i), b.get(i))) return false;
        }
        return true;
    }

    private void syncChildren(final List<E> currentList) {
        this.internalChange = true;
        try {
            boolean custom = this.isCustomEquality();
            Object[] customKeys = custom ? new Object[currentList.size()] : null;
            Set<Object> currentItems = this.createKeySet(currentList.size());
            if (custom) {
                for (int i = 0; i < currentList.size(); i++) {
                    Object key = this.toCacheKey(currentList.get(i));
                    customKeys[i] = key;
                    currentItems.add(key);
                }
            } else {
                currentItems.addAll(currentList);
            }
            Set<Component> children = identitySet(this.children());
            this.componentCache.entrySet().removeIf(entry -> !currentItems.contains(entry.getKey()) || !children.contains(entry.getValue()));

            Set<Component> managedComponents = identitySet(this.componentCache.values());
            for (Component child : children) {
                if (!managedComponents.contains(child)) {
                    this.remove(child);
                }
            }

            this.orderMap.clear();
            for (int i = 0; i < currentList.size(); i++) {
                E item = currentList.get(i);
                Object key = custom ? customKeys[i] : item;
                Component component = this.componentCache.computeIfAbsent(key, k -> {
                    Component c = this.componentFactory.apply(item);
                    this.add(c);
                    return c;
                });
                this.orderMap.put(component, i);
            }
            this.sort(this.orderComparator);

            this.lastSeenList.clear();
            this.lastSeenList.addAll(currentList);
            this.childrenDirty = false;
        } finally {
            this.internalChange = false;
        }
    }

    private boolean isCustomEquality() {
        return this.itemEquality != ItemEquality.IDENTITY && this.itemEquality != ItemEquality.EQUALS;
    }

    private Object toCacheKey(final E item) {
        return this.isCustomEquality() ? new ItemKey<>(item, this.itemEquality) : item;
    }

    private Map<Object, Component> createCacheMap(final int expectedSize) {
        if (this.itemEquality == ItemEquality.IDENTITY) {
            return new IdentityHashMap<>(expectedSize);
        }
        return new HashMap<>(expectedSize);
    }

    private Set<Object> createKeySet(final int expectedSize) {
        if (this.itemEquality == ItemEquality.IDENTITY) {
            return Collections.newSetFromMap(new IdentityHashMap<>(expectedSize));
        }
        return new HashSet<>(expectedSize);
    }

    private static <T> Set<T> identitySet(final Collection<T> elements) {
        Set<T> set = Collections.newSetFromMap(new IdentityHashMap<>());
        set.addAll(elements);
        return set;
    }


    @FunctionalInterface
    public interface ItemEquality<E> {

        ItemEquality<Object> IDENTITY = of((a, b) -> a == b, System::identityHashCode);
        ItemEquality<Object> EQUALS = of(Objects::equals, Objects::hashCode);

        static <E> ItemEquality<E> byKey(final Function<? super E, ?> keyExtractor) {
            return of(
                    (a, b) -> a == null || b == null ? a == b : Objects.equals(keyExtractor.apply(a), keyExtractor.apply(b)),
                    item -> item == null ? 0 : Objects.hashCode(keyExtractor.apply(item))
            );
        }

        static <E> ItemEquality<E> of(final BiPredicate<? super E, ? super E> equals, final ToIntFunction<? super E> hashCode) {
            return new ItemEquality<>() {
                @Override
                public boolean areEqual(final E a, final E b) {
                    return equals.test(a, b);
                }

                @Override
                public int hash(final E item) {
                    return hashCode.applyAsInt(item);
                }
            };
        }

        boolean areEqual(final E a, final E b);

        default int hash(final E item) {
            return 0;
        }

    }

    private static final class ItemKey<E> {
        private final E item;
        private final ItemEquality<? super E> equality;
        private final int hash;

        private ItemKey(final E item, final ItemEquality<? super E> equality) {
            this.item = item;
            this.equality = equality;
            this.hash = equality.hash(item);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof ItemKey<?> other)) return false;
            return this.equality.areEqual(this.item, (E) other.item);
        }
    }

}
