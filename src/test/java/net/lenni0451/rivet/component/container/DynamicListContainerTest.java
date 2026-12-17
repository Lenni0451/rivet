package net.lenni0451.rivet.component.container;

import net.lenni0451.rivet.component.Component;
import net.lenni0451.rivet.layout.fullsize.FullSizeLayout;
import net.lenni0451.rivet.math.Size;
import net.lenni0451.rivet.parser.ParserRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class DynamicListContainerTest {

    private static final Size SIZE = new Size(100, 100);

    private List<String> items;
    private Map<Component, String> itemsByComponent;
    private int createdComponents;
    private DynamicListContainer<String> container;

    @BeforeEach
    void setUp() {
        this.items = new ArrayList<>(List.of("a", "b", "c"));
        this.itemsByComponent = new IdentityHashMap<>();
        this.createdComponents = 0;
        this.container = new DynamicListContainer<>(FullSizeLayout.INSTANCE, this.items, item -> {
            Component component = new Container(FullSizeLayout.INSTANCE);
            this.itemsByComponent.put(component, item);
            this.createdComponents++;
            return component;
        });
        this.container.layout(SIZE);
    }

    private List<String> childItems() {
        return this.container.children().stream().map(this.itemsByComponent::get).toList();
    }

    @Test
    void testChildrenFollowList() {
        assertEquals(List.of("a", "b", "c"), this.childItems());

        this.items.remove("b");
        this.items.add(0, "d");
        this.container.layout(SIZE);

        assertEquals(List.of("d", "a", "c"), this.childItems());
        assertEquals(4, this.createdComponents);
    }

    @Test
    void testUnchangedListKeepsComponents() {
        List<Component> children = this.container.children();

        this.container.layout(SIZE);

        assertEquals(children, this.container.children());
        assertEquals(3, this.createdComponents);
    }

    @Test
    void testManuallyRemovedComponentIsRecreatedInPlace() {
        Component removed = this.container.children().get(1);
        Component kept = this.container.children().get(0);

        this.container.remove(removed);
        this.container.layout(SIZE);

        assertEquals(List.of("a", "b", "c"), this.childItems());
        assertFalse(this.container.children().contains(removed));
        assertSame(kept, this.container.children().get(0));
        assertEquals(4, this.createdComponents);
    }

    @Test
    void testManualClearRecreatesAllComponents() {
        this.container.clear();
        assertTrue(this.container.children().isEmpty());

        this.container.layout(SIZE);

        assertEquals(List.of("a", "b", "c"), this.childItems());
        assertEquals(6, this.createdComponents);
    }

    @Test
    void testManuallyAddedComponentIsRemoved() {
        Component foreign = new Container(FullSizeLayout.INSTANCE);

        this.container.add(foreign);
        this.container.layout(SIZE);

        assertFalse(this.container.children().contains(foreign));
        assertEquals(List.of("a", "b", "c"), this.childItems());
        assertEquals(3, this.createdComponents);
    }

    @Test
    void testReaddingManagedComponentKeepsSingleComponentPerItem() {
        List<Component> children = this.container.children();

        this.container.add(children.get(0));
        this.container.layout(SIZE);

        assertEquals(children, this.container.children());
        assertEquals(3, this.createdComponents);
    }

    @Test
    void testReplacingItemWithEqualInstanceRemovesOldComponent() {
        Component oldComponent = this.container.children().get(0);

        this.items.set(0, new String("a"));
        this.container.layout(SIZE);

        assertEquals(List.of("a", "b", "c"), this.childItems());
        assertFalse(this.container.children().contains(oldComponent));
        assertEquals(4, this.createdComponents);
    }

    @Test
    void testRecreateDoesNotTriggerResync() {
        Component first = this.container.children().get(0);
        Component second = this.container.children().get(1);

        this.container.recreate("b");
        assertNotSame(second, this.container.children().get(1));
        Component recreated = this.container.children().get(1);
        this.container.layout(SIZE);

        assertEquals(List.of("a", "b", "c"), this.childItems());
        assertSame(first, this.container.children().get(0));
        assertSame(recreated, this.container.children().get(1));
        assertEquals(4, this.createdComponents);
    }

    @Test
    void testDuplicateItemsShareOneComponent() {
        this.items.add(this.items.get(0));
        this.container.layout(SIZE);

        assertEquals(3, this.container.children().size());
        assertEquals(3, this.createdComponents);
    }

    @Test
    void testEqualsStrategyKeepsComponentForEqualInstance() {
        this.container.itemEquality(DynamicListContainer.ItemEquality.EQUALS);
        this.container.layout(SIZE);
        Component first = this.container.children().get(0);

        this.items.set(0, new String("a"));
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);

        assertSame(first, this.container.children().get(0));
        assertEquals(3, this.createdComponents);
    }

    @Test
    void testEqualsStrategyPreservesEqualItemsDuringResync() {
        this.container.itemEquality(DynamicListContainer.ItemEquality.EQUALS);
        this.container.layout(SIZE);
        Component first = this.container.children().get(0);

        this.items.set(0, new String("a"));
        this.items.add("d");
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);

        assertSame(first, this.container.children().get(0));
        assertEquals(4, this.container.children().size());
        assertEquals(4, this.createdComponents);
    }

    @Test
    void testEqualsStrategyRecreateMatchesByEquals() {
        this.container.itemEquality(DynamicListContainer.ItemEquality.EQUALS);
        this.container.layout(SIZE);
        Component first = this.container.children().get(0);

        this.container.recreate(new String("a"));
        Component recreated = this.container.children().get(0);
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);

        assertNotSame(first, recreated);
        assertSame(recreated, this.container.children().get(0));
        assertEquals(4, this.createdComponents);
    }

    @Test
    void testByKeyStrategy() {
        record Entry(int id, String label) {
        }

        List<Entry> entries = new ArrayList<>(List.of(new Entry(1, "one"), new Entry(2, "two")));
        int[] created = {0};
        DynamicListContainer<Entry> entryContainer = new DynamicListContainer<>(FullSizeLayout.INSTANCE, entries, item -> {
            created[0]++;
            return new Container(FullSizeLayout.INSTANCE);
        }).itemEquality(DynamicListContainer.ItemEquality.byKey(Entry::id));
        entryContainer.layout(SIZE);

        Component first = entryContainer.children().get(0);
        Component second = entryContainer.children().get(1);

        entries.set(0, new Entry(1, "ONE"));
        entryContainer.frameListener().call(Runnable::run);
        entryContainer.layout(SIZE);

        assertSame(first, entryContainer.children().get(0));
        assertSame(second, entryContainer.children().get(1));
        assertEquals(2, created[0]);

        entries.set(0, new Entry(3, "three"));
        entryContainer.frameListener().call(Runnable::run);
        entryContainer.layout(SIZE);

        assertNotSame(first, entryContainer.children().get(0));
        assertSame(second, entryContainer.children().get(1));
        assertEquals(3, created[0]);
    }

    @Test
    void testCustomLambdaStrategyWithoutHash() {
        this.container.itemEquality((a, b) -> a.equalsIgnoreCase(b));
        this.container.layout(SIZE);
        Component first = this.container.children().get(0);

        this.items.set(0, "A");
        this.items.add("d");
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);

        assertSame(first, this.container.children().get(0));
        assertEquals(4, this.container.children().size());
        assertEquals(4, this.createdComponents);

        this.container.recreate("A");
        assertNotSame(first, this.container.children().get(0));
        assertEquals(5, this.createdComponents);
    }

    @Test
    void testCustomStrategyWithHash() {
        this.container.itemEquality(DynamicListContainer.ItemEquality.of(
                String::equalsIgnoreCase,
                s -> s.toLowerCase(Locale.ROOT).hashCode()
        ));
        this.container.layout(SIZE);
        Component first = this.container.children().get(0);

        this.items.set(0, "A");
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);

        assertSame(first, this.container.children().get(0));
        assertEquals(3, this.createdComponents);
    }

    @Test
    void testSwitchingItemEqualityAtRuntime() {
        Component first = this.container.children().get(0);

        // IDENTITY -> EQUALS
        this.container.itemEquality(DynamicListContainer.ItemEquality.EQUALS);
        this.items.set(0, new String("a"));
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);
        assertSame(first, this.container.children().get(0));
        assertEquals(3, this.createdComponents);

        // EQUALS -> custom
        this.container.itemEquality((a, b) -> a.equalsIgnoreCase(b));
        this.items.set(0, "A");
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);
        assertSame(first, this.container.children().get(0));
        assertEquals(3, this.createdComponents);

        // custom -> IDENTITY
        this.container.itemEquality(DynamicListContainer.ItemEquality.IDENTITY);
        this.items.set(0, new String("a"));
        this.container.frameListener().call(Runnable::run);
        this.container.layout(SIZE);
        assertNotSame(first, this.container.children().get(0));
        assertEquals(4, this.createdComponents);
    }

    @Test
    void testItemEqualityParser() {
        ParserRegistry registry = ParserRegistry.standard();

        assertSame(DynamicListContainer.ItemEquality.IDENTITY, registry.parse(DynamicListContainer.ItemEquality.class, "identity"));
        assertSame(DynamicListContainer.ItemEquality.IDENTITY, registry.parse(DynamicListContainer.ItemEquality.class, "IDENTITY"));
        assertSame(DynamicListContainer.ItemEquality.EQUALS, registry.parse(DynamicListContainer.ItemEquality.class, "equals"));
        assertEquals("identity", registry.format(DynamicListContainer.ItemEquality.class, DynamicListContainer.ItemEquality.IDENTITY));
        assertEquals("equals", registry.format(DynamicListContainer.ItemEquality.class, DynamicListContainer.ItemEquality.EQUALS));
        assertThrows(IllegalArgumentException.class, () -> registry.parse(DynamicListContainer.ItemEquality.class, "unknown"));
    }

}
