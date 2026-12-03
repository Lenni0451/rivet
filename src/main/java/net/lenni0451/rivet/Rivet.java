package net.lenni0451.rivet;

import lombok.Getter;
import lombok.experimental.Accessors;
import net.lenni0451.rivet.backend.Backend;
import net.lenni0451.rivet.backend.input.TextInput;
import net.lenni0451.rivet.backend.render.Renderer;
import net.lenni0451.rivet.component.Component;
import net.lenni0451.rivet.component.container.Container;
import net.lenni0451.rivet.dragdrop.DragAndDropManager;
import net.lenni0451.rivet.dragdrop.DragOverEvent;
import net.lenni0451.rivet.dragdrop.DropEvent;
import net.lenni0451.rivet.event.ListenerList;
import net.lenni0451.rivet.event.PrePostListenerList;
import net.lenni0451.rivet.event.listener.BiVoidListener;
import net.lenni0451.rivet.event.listener.NullaryVoidListener;
import net.lenni0451.rivet.event.listener.ReturnableListener;
import net.lenni0451.rivet.input.keyboard.CharEvent;
import net.lenni0451.rivet.input.keyboard.KeyEvent;
import net.lenni0451.rivet.input.mouse.MouseButtonEvent;
import net.lenni0451.rivet.input.mouse.MouseMoveEvent;
import net.lenni0451.rivet.input.mouse.MouseScrollEvent;
import net.lenni0451.rivet.layer.Layer;
import net.lenni0451.rivet.layer.LayerBucket;
import net.lenni0451.rivet.layer.LayerList;
import net.lenni0451.rivet.layout.Layout;
import net.lenni0451.rivet.math.Rectangle;
import net.lenni0451.rivet.math.Size;
import net.lenni0451.rivet.math.WindowScale;
import net.lenni0451.rivet.theme.Theme;
import net.lenni0451.rivet.utils.ContainerMouseHandler;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

@Accessors(fluent = true, chain = true, makeFinal = true)
public final class Rivet {

    @Getter
    private final Backend backend;
    private final LayerList layers;
    private final MouseHandler mouseHandler = new MouseHandler();
    @Getter
    private final DragAndDropManager dragAndDropManager = new DragAndDropManager(this);
    @Getter
    private Size size;
    @Getter
    private final WindowScale scale = new WindowScale(this::invalidateLayouts);
    @Getter
    private Component focusedComponent;
    private Component textInputOwner;
    @Getter
    private Theme theme;
    @Getter
    private final Tasks tasks = new Tasks();
    private float lastMouseX = -Float.MAX_VALUE;
    private float lastMouseY = -Float.MAX_VALUE;

    @Getter
    private final PrePostListenerList<BiVoidListener<Component, Component>, Consumer<Component>> focusChangeListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, KeyEvent>, BiConsumer<KeyEvent, Boolean>> keyDownListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, KeyEvent>, BiConsumer<KeyEvent, Boolean>> keyUpListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, CharEvent>, BiConsumer<CharEvent, Boolean>> charTypedListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, MouseButtonEvent>, BiConsumer<MouseButtonEvent, Boolean>> mouseDownListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, MouseButtonEvent>, BiConsumer<MouseButtonEvent, Boolean>> mouseUpListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, MouseMoveEvent>, BiConsumer<MouseMoveEvent, Boolean>> mouseMoveListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, MouseScrollEvent>, BiConsumer<MouseScrollEvent, Boolean>> mouseScrollListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, DropEvent>, BiConsumer<DropEvent, Boolean>> dropListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, DragOverEvent>, BiConsumer<DragOverEvent, Boolean>> dragOverListener = new PrePostListenerList<>();
    @Getter
    private final ListenerList<NullaryVoidListener> dragLeaveListener = new ListenerList<>();
    @Getter
    private final ListenerList<Runnable> renderListener = new ListenerList<>();

    public Rivet(final Backend backend, final Layout layout, final Size size) {
        this.backend = backend;
        this.layers = new LayerList(this, new Container(layout));
        this.size = size;
        this.theme = new DefaultTheme();
        this.theme.apply(this);
    }

    public Container root() {
        return this.baseLayer().container();
    }

    public Layer baseLayer() {
        return this.layers.baseLayer();
    }

    public List<Layer> layers() {
        return this.layers.get();
    }

    public Rivet addLayer(final Layer layer) {
        this.layers.add(layer);
        layer.container().setRivet(this, layer);
        layer.invalidateLayout();
        return this;
    }

    public boolean removeLayer(final Layer layer) {
        if (this.layers.remove(layer)) {
            this.mouseHandler.checkAndRemove(layer);
            layer.container().setRivet(null, null);
            this.tasks.beforeNextFrame(this::updateMouseState);
            return true;
        }
        return false;
    }

    public Rivet size(final Size size) {
        if (!this.size.equals(size)) {
            this.size = size;
            this.invalidateLayouts();
        }
        return this;
    }

    private void invalidateLayouts() {
        for (Layer layer : this.layers.get()) {
            layer.invalidateLayout();
        }
    }

    public Size scaledSize() {
        return this.scale.scale(this.size);
    }

    public Rivet focusedComponent(final Component component) {
        if (component != null) {
            if (component.disabled().get()) return this;
            if (component.rivet() != this) return this;
        }
        if (this.focusedComponent == component) return this;
        this.focusChangeListener.callVoid(
                (listener, ctx) -> listener.accept(ctx, this.focusedComponent, component),
                listener -> listener.accept(component),
                () -> {
                    if (this.focusedComponent != null) {
                        this.focusedComponent.onFocusLost();
                    }
                    this.focusedComponent = component;
                    this.updateTextInput();
                    if (component != null) {
                        component.onFocusGained();
                    }
                }
        );
        return this;
    }

    public Rivet updateTextInput() {
        Component owner = this.focusedComponent;
        while (owner != null && !owner.acceptsTextInput().get()) {
            owner = owner.parent() instanceof Component parent ? parent : null;
        }

        TextInput textInput = this.backend.textInput();
        if (owner == null) {
            if (textInput.active()) textInput.stop();
        } else if (!textInput.active()) {
            textInput.start();
        } else if (owner != this.textInputOwner) {
            textInput.clear();
        }
        this.textInputOwner = owner;
        return this;
    }

    public Rivet theme(final Theme theme) {
        this.theme = theme;
        this.theme.apply(this);
        for (Layer layer : this.layers.get()) {
            layer.container().onThemeChanged();
        }
        this.recalculateNextFrame();
        return this;
    }

    public Rivet recalculateNextFrame() {
        for (Layer layer : this.layers.get()) {
            layer.container().invalidateLayoutTree();
            layer.recalculateNextFrame(true);
        }
        return this;
    }

    public Rivet updateMouseState() {
        if (this.layers.get().stream().anyMatch(Layer::recalculateNextFrame)) {
            return this;
        }
        if (this.lastMouseX != -Float.MAX_VALUE && this.lastMouseY != -Float.MAX_VALUE) {
            this.onMouseMove(new MouseMoveEvent(this.lastMouseX, this.lastMouseY, Set.of()));
        }
        return this;
    }

    public Rivet unfocus() {
        this.lastMouseX = -Float.MAX_VALUE;
        this.lastMouseY = -Float.MAX_VALUE;
        this.mouseHandler.clear();
        if (this.dragAndDropManager.isDragging()) {
            this.dragAndDropManager.cancelDrag();
        }
        return this;
    }

    public void dispose() {
        this.unfocus();
        for (Layer layer : this.layers.get()) {
            if (layer.bucket().equals(LayerBucket.BASE)) {
                layer.container().clear();
            } else {
                this.removeLayer(layer);
            }
        }
    }


    public boolean onKeyDown(final KeyEvent event) {
        return this.keyDownListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event),
                (listener, handled) -> listener.accept(event, handled),
                () -> {
                    if (this.focusedComponent != null) {
                        Component current = this.focusedComponent;
                        while (true) {
                            if (current.onKeyDown(event)) return true;
                            if (current.parent() instanceof Component parent) {
                                current = parent;
                            } else {
                                break;
                            }
                        }
                    }
                    return false;
                }
        );
    }

    public boolean onKeyUp(final KeyEvent event) {
        return this.keyUpListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event),
                (listener, handled) -> listener.accept(event, handled),
                () -> {
                    if (this.focusedComponent != null) {
                        Component current = this.focusedComponent;
                        while (true) {
                            if (current.onKeyUp(event)) return true;
                            if (current.parent() instanceof Component parent) {
                                current = parent;
                            } else {
                                break;
                            }
                        }
                    }
                    return false;
                }
        );
    }

    public boolean onCharTyped(final CharEvent event) {
        if (!this.backend.textInput().active()) return false;
        return this.charTypedListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event),
                (listener, handled) -> listener.accept(event, handled),
                () -> {
                    if (this.focusedComponent != null) {
                        Component current = this.focusedComponent;
                        while (true) {
                            if (current.onCharTyped(event)) return true;
                            if (current.parent() instanceof Component parent) {
                                current = parent;
                            } else {
                                break;
                            }
                        }
                    }
                    return false;
                }
        );
    }

    public boolean onMouseDown(final MouseButtonEvent event) {
        this.lastMouseX = event.x();
        this.lastMouseY = event.y();
        if (event.x() < 0 || event.x() >= this.size.width()) return false;
        if (event.y() < 0 || event.y() >= this.size.height()) return false;

        float x = this.scale.scale(event.x());
        float y = this.scale.scale(event.y());
        MouseButtonEvent scaledEvent = event.withX(x).withY(y);
        return this.mouseDownListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, scaledEvent),
                (listener, handled) -> listener.accept(scaledEvent, handled),
                () -> this.mouseHandler.onMouseDown(this, scaledEvent, this.scaledSize()).handled()
        );
    }

    public boolean onMouseUp(final MouseButtonEvent event) {
        this.lastMouseX = event.x();
        this.lastMouseY = event.y();
        if (!this.dragAndDropManager.isDragging() && !this.mouseHandler.isMouseHeld()) {
            if (event.x() < 0 || event.x() >= this.size.width()) return false;
            if (event.y() < 0 || event.y() >= this.size.height()) return false;
        }

        float x = this.scale.scale(event.x());
        float y = this.scale.scale(event.y());
        MouseButtonEvent scaledEvent = event.withX(x).withY(y);
        return this.mouseUpListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, scaledEvent),
                (listener, handled) -> listener.accept(scaledEvent, handled),
                () -> {
                    boolean dragHandled = this.dragAndDropManager.onMouseUp(scaledEvent, this.layers::interactableLayers);
                    boolean mouseHandled = this.mouseHandler.onMouseUp(this, scaledEvent, this.scaledSize()).handled();
                    return dragHandled || mouseHandled;
                }
        );
    }

    public boolean onMouseMove(final MouseMoveEvent event) {
        this.lastMouseX = event.x();
        this.lastMouseY = event.y();

        float x = this.scale.scale(event.x());
        float y = this.scale.scale(event.y());
        MouseMoveEvent scaledEvent = event.withX(x).withY(y);
        return this.mouseMoveListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, scaledEvent),
                (listener, handled) -> listener.accept(scaledEvent, handled),
                () -> {
                    boolean dragHandled = this.dragAndDropManager.onMouseMove(scaledEvent, this.layers::interactableLayers);
                    boolean mouseHandled = this.mouseHandler.onMouseMove(scaledEvent, this.scaledSize()).handled();
                    return dragHandled || mouseHandled;
                }
        );
    }

    public boolean onMouseScroll(final MouseScrollEvent event) {
        this.lastMouseX = event.x();
        this.lastMouseY = event.y();
        if (event.x() < 0 || event.x() >= this.size.width()) return false;
        if (event.y() < 0 || event.y() >= this.size.height()) return false;

        float x = this.scale.scale(event.x());
        float y = this.scale.scale(event.y());
        MouseScrollEvent scaledEvent = event.withX(x).withY(y);
        return this.mouseScrollListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, scaledEvent),
                (listener, handled) -> listener.accept(scaledEvent, handled),
                () -> this.mouseHandler.onMouseScroll(scaledEvent, this.scaledSize()).handled()
        );
    }

    public boolean onDrop(final DropEvent event) {
        this.lastMouseX = event.x();
        this.lastMouseY = event.y();
        if (event.x() < 0 || event.x() >= this.size.width()) {
            this.onDragLeave();
            return false;
        }
        if (event.y() < 0 || event.y() >= this.size.height()) {
            this.onDragLeave();
            return false;
        }

        float x = this.scale.scale(event.x());
        float y = this.scale.scale(event.y());
        DropEvent scaledEvent = event.withX(x).withY(y);
        return this.dropListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, scaledEvent),
                (listener, handled) -> listener.accept(scaledEvent, handled),
                () -> this.dragAndDropManager.onDrop(scaledEvent, this.layers::interactableLayers)
        );
    }

    public boolean onDragOver(final DragOverEvent event) {
        this.lastMouseX = event.x();
        this.lastMouseY = event.y();
        if (event.x() < 0 || event.x() >= this.size.width()) {
            this.onDragLeave();
            return false;
        }
        if (event.y() < 0 || event.y() >= this.size.height()) {
            this.onDragLeave();
            return false;
        }

        float x = this.scale.scale(event.x());
        float y = this.scale.scale(event.y());
        DragOverEvent scaledEvent = event.withX(x).withY(y);
        return this.dragOverListener.<Boolean>callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, scaledEvent),
                (listener, handled) -> listener.accept(scaledEvent, handled),
                () -> this.dragAndDropManager.onDragOver(scaledEvent, this.layers::interactableLayers)
        );
    }

    public void onDragLeave() {
        this.dragLeaveListener.callVoid(NullaryVoidListener::accept, this.dragAndDropManager::onDragLeave);
    }

    public <R extends Renderer> R render(final R renderer) {
        this.tasks.runTasks();
        this.renderListener.call(Runnable::run);

        Size scaledSize = this.scaledSize();
        renderer.scale(this.scale.scaleFactor(), () -> {
            for (Layer layer : this.layers.get()) {
                if (layer.container().rivet() == null) continue;
                if (layer.recalculateNextFrame()) {
                    layer.recalculateNextFrame(false);
                    layer.container().layout(scaledSize);
                    this.updateMouseState();
                }
                if (layer.container().rivet() == null) continue;
                layer.container().render(renderer, scaledSize, new Rectangle(scaledSize));
            }
        });
        return renderer;
    }


    private static class DefaultTheme extends Theme {
        @Override
        protected void addValues(final Rivet rivet, final Values values) {
        }
    }

    private class MouseHandler extends ContainerMouseHandler<Layer> {
        @Override
        protected Component map(final Layer element) {
            return element.container();
        }

        @Override
        protected Rectangle relativeBounds(final Size containerBounds, final Layer element) {
            return new Rectangle(Rivet.this.scaledSize());
        }

        @Override
        protected List<Layer> elementsAt(final float x, final float y, final Size containerBounds) {
            if (x < 0 || x >= containerBounds.width() || y < 0 || y >= containerBounds.height()) return List.of();
            return Rivet.this.layers.interactableLayers();
        }
    }

}
