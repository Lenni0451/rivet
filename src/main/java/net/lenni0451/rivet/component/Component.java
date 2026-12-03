package net.lenni0451.rivet.component;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.lenni0451.rivet.Rivet;
import net.lenni0451.rivet.backend.render.Renderer;
import net.lenni0451.rivet.dragdrop.DragOverEvent;
import net.lenni0451.rivet.dragdrop.DropEvent;
import net.lenni0451.rivet.event.ListenerList;
import net.lenni0451.rivet.event.PrePostListenerList;
import net.lenni0451.rivet.event.listener.BiReturnableListener;
import net.lenni0451.rivet.event.listener.NullaryVoidListener;
import net.lenni0451.rivet.event.listener.ReturnableListener;
import net.lenni0451.rivet.event.listener.TriConsumer;
import net.lenni0451.rivet.input.keyboard.CharEvent;
import net.lenni0451.rivet.input.keyboard.KeyEvent;
import net.lenni0451.rivet.input.mouse.MouseButton;
import net.lenni0451.rivet.input.mouse.MouseButtonEvent;
import net.lenni0451.rivet.input.mouse.MouseMoveEvent;
import net.lenni0451.rivet.input.mouse.MouseScrollEvent;
import net.lenni0451.rivet.layout.LayoutOptions;
import net.lenni0451.rivet.math.Rectangle;
import net.lenni0451.rivet.math.Size;
import net.lenni0451.rivet.property.BooleanProperty;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@Accessors(fluent = true, chain = true, makeFinal = true)
public abstract class Component {

    @Getter
    private Rivet rivet;
    @Getter
    @Nullable
    private Parent parent;
    @Getter
    private Size minSize = Size.EMPTY;
    @Getter
    private Size maxSize = new Size(Float.MAX_VALUE, Float.MAX_VALUE);
    @Getter
    private LayoutOptions layoutOptions;
    @Getter
    private Capabilities capabilities = new Capabilities();
    @Getter
    private final BooleanProperty disabled = new BooleanProperty(false);
    @Getter
    private final BooleanProperty acceptsTextInput = new BooleanProperty(false);

    @Getter
    private boolean hovered = false;
    private final Set<MouseButton> pressedButtons = EnumSet.noneOf(MouseButton.class);

    private final AtomicInteger layoutVersion = new AtomicInteger();
    private IdealSizeEntry latestIdealSize;
    private IdealSizeEntry previousIdealSize;
    private int arrangedVersion = -1;
    private Size arrangedSize;

    @Getter
    private final ListenerList<Runnable> addedListener = new ListenerList<>();
    @Getter
    private final ListenerList<Runnable> removedListener = new ListenerList<>();
    @Getter
    private final ListenerList<Runnable> disabledListener = new ListenerList<>();
    @Getter
    private final ListenerList<Runnable> enabledListener = new ListenerList<>();
    @Getter
    private final PrePostListenerList<Runnable, Runnable> themeChangedListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<NullaryVoidListener, Runnable> focusGainedListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<NullaryVoidListener, Runnable> focusLostListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, KeyEvent>, BiConsumer<KeyEvent, Boolean>> keyDownListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, KeyEvent>, BiConsumer<KeyEvent, Boolean>> keyUpListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<ReturnableListener<Boolean, CharEvent>, BiConsumer<CharEvent, Boolean>> charTypedListener = new PrePostListenerList<>();
    @Getter
    private final ListenerList<NullaryVoidListener> mouseEnterListener = new ListenerList<>();
    @Getter
    private final ListenerList<NullaryVoidListener> mouseLeaveListener = new ListenerList<>();
    @Getter
    private final PrePostListenerList<BiReturnableListener<Boolean, MouseButtonEvent, Size>, TriConsumer<MouseButtonEvent, Size, Boolean>> mouseDownListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<BiReturnableListener<Boolean, MouseButtonEvent, Size>, TriConsumer<MouseButtonEvent, Size, Boolean>> mouseUpListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<BiReturnableListener<Boolean, MouseMoveEvent, Size>, TriConsumer<MouseMoveEvent, Size, Boolean>> mouseMoveListener = new PrePostListenerList<>();
    @Getter
    private final PrePostListenerList<BiReturnableListener<Boolean, MouseScrollEvent, Size>, TriConsumer<MouseScrollEvent, Size, Boolean>> mouseScrollListener = new PrePostListenerList<>();
    @Getter
    private final ListenerList<BiReturnableListener<Boolean, DropEvent, Size>> dropListener = new ListenerList<>();
    @Getter
    private final ListenerList<BiReturnableListener<Boolean, DragOverEvent, Size>> dragOverListener = new ListenerList<>();
    @Getter
    private final ListenerList<NullaryVoidListener> dragLeaveListener = new ListenerList<>();
    @Getter
    private final ListenerList<PositionUpdateListener> positionUpdateListener = new ListenerList<>();
    @Getter
    private final ListenerList<Runnable> frameListener = new ListenerList<>(empty -> this.updateFrameTask());
    private final Runnable frameTask = () -> {
        if (this.rivet == null) return;
        this.frameListener.call(Runnable::run);
    };
    private boolean frameTaskRegistered = false;

    {
        this.disabled.syncListener().add(disabled -> {
            if (disabled) {
                this.resetMouseState();
                if (this.rivet != null && this.rivet.focusedComponent() == this) {
                    this.rivet.focusedComponent(null);
                }
                this.disabledListener.call(Runnable::run);
                this.onDisabledInternal();
            } else {
                this.enabledListener.call(Runnable::run);
                this.onEnabledInternal();
            }
        });
        this.acceptsTextInput.syncListener().add(accepts -> {
            if (this.rivet != null) {
                this.rivet.updateTextInput();
            }
        });
    }

    public final void setRivet(@Nullable final Rivet rivet, @Nullable final Parent parent) {
        if (rivet == null) {
            if (parent != null) {
                throw new IllegalArgumentException("Parent must be null when detaching from Rivet");
            }
            if (this.rivet == null) {
                throw new IllegalStateException("Component is not attached to any Rivet instance");
            }
            if (this.rivet.focusedComponent() == this) {
                this.rivet.focusedComponent(null);
            }
            this.removedListener.call(Runnable::run);
            this.onRemovedInternal();
            this.resetMouseState();
            this.unregisterFrameTask();
            this.rivet = null;
            this.parent = null;
            this.layoutVersion.incrementAndGet();
            for (PositionUpdateListener listener : this.positionUpdateListener.listeners()) {
                listener.lastPosition = null;
            }
        } else {
            if (parent == null) {
                throw new IllegalArgumentException("Parent must not be null when attaching to Rivet");
            }
            if (this.rivet != null) {
                throw new IllegalStateException("Component is already attached to a Rivet instance");
            }
            this.rivet = rivet;
            this.parent = parent;
            this.layoutVersion.incrementAndGet();
            for (PositionUpdateListener listener : this.positionUpdateListener.listeners()) {
                listener.lastPosition = null;
            }
            this.updateFrameTask();
            this.addedListener.call(Runnable::run);
            this.onAddedInternal();
        }
    }

    public final boolean attached() {
        return this.rivet != null;
    }

    public final Component minSize(final float width, final float height) {
        return this.minSize(new Size(width, height));
    }

    public final Component minSize(final Size minSize) {
        if (!this.minSize.equals(minSize)) {
            this.minSize = minSize;
            this.invalidateLayout();
        }
        return this;
    }

    public final Component maxSize(final float width, final float height) {
        return this.maxSize(new Size(width, height));
    }

    public final Component maxSize(final Size maxSize) {
        if (!this.maxSize.equals(maxSize)) {
            this.maxSize = maxSize;
            this.invalidateLayout();
        }
        return this;
    }

    public final Component fixedSize(final Size size) {
        return this.fixedSize(size.width(), size.height());
    }

    public final Component fixedSize(final float width, final float height) {
        Size newMinSize = this.minSize;
        Size newMaxSize = this.maxSize;
        if (width >= 0) {
            newMinSize = newMinSize.withWidth(width);
            newMaxSize = newMaxSize.withWidth(width);
        }
        if (height >= 0) {
            newMinSize = newMinSize.withHeight(height);
            newMaxSize = newMaxSize.withHeight(height);
        }
        if (!this.minSize.equals(newMinSize) || !this.maxSize.equals(newMaxSize)) {
            this.minSize = newMinSize;
            this.maxSize = newMaxSize;
            this.invalidateLayout();
        }
        return this;
    }

    public final Component layoutOptions(final LayoutOptions layoutOptions) {
        if (!Objects.equals(this.layoutOptions, layoutOptions)) {
            this.layoutOptions = layoutOptions;
            this.invalidateLayout();
        }
        return this;
    }

    public final Component capabilities(final Capabilities capabilities) {
        this.capabilities = capabilities;
        return this;
    }

    public final Component capabilities(final Consumer<Capabilities> capabilities) {
        capabilities.accept(this.capabilities);
        return this;
    }

    public final Component enabled(final boolean enabled) {
        this.disabled.set(!enabled);
        return this;
    }

    public final Component disabled(final boolean disabled) {
        this.disabled.set(disabled);
        return this;
    }

    public final boolean pressed() {
        return !this.pressedButtons.isEmpty();
    }

    public final boolean pressed(final MouseButton button) {
        return this.pressedButtons.contains(button);
    }

    public final Set<MouseButton> pressedButtons() {
        return Collections.unmodifiableSet(this.pressedButtons);
    }

    private void resetMouseState() {
        this.hovered = false;
        this.pressedButtons.clear();
    }

    public final Rectangle relativeBounds() {
        if (this.parent == null) return Rectangle.EMPTY;
        return this.parent.childBounds(this);
    }

    public final Rectangle absoluteBounds() {
        if (this.parent == null) return Rectangle.EMPTY;
        Rectangle parentBounds = this.parent.absoluteBounds();
        Rectangle relative = this.relativeBounds();
        return new Rectangle(parentBounds.x() + relative.x(), parentBounds.y() + relative.y(), relative.width(), relative.height());
    }

    public final boolean isDescendantOf(final Component parent) {
        Component current = this;
        while (true) {
            if (current == parent) {
                return true;
            } else if (current.parent() instanceof Component p) {
                current = p;
            } else {
                return false;
            }
        }
    }

    public final void scrollIntoView() {
        this.scrollIntoView(false);
    }

    public final void scrollIntoView(final boolean immediate) {
        this.scrollIntoView(new Rectangle(0, 0, this.relativeBounds().size()), immediate);
    }

    public final void scrollIntoView(final Rectangle area) {
        this.scrollIntoView(area, false);
    }

    public final void scrollIntoView(final Rectangle area, final boolean immediate) {
        if (this.parent != null) {
            this.parent.requestScrollIntoView(this, area, immediate);
        }
    }

    public final void invalidateLayout() {
        this.layoutVersion.incrementAndGet();
        if (this.parent != null) this.parent.invalidateLayout();
    }

    public final void invalidateLayoutTree() {
        this.layoutVersion.incrementAndGet();
        if (this instanceof Parent self) {
            for (Component child : self.children()) {
                child.invalidateLayoutTree();
            }
        }
    }

    private void updateFrameTask() {
        if (this.rivet == null) return;
        boolean shouldRegister = !this.frameListener.isEmpty();
        if (shouldRegister && !this.frameTaskRegistered) {
            this.rivet.renderListener().add(this.frameTask);
            this.frameTaskRegistered = true;
        } else if (!shouldRegister && this.frameTaskRegistered) {
            this.unregisterFrameTask();
        }
    }

    private void unregisterFrameTask() {
        if (this.frameTaskRegistered) {
            this.rivet.renderListener().remove(this.frameTask);
            this.frameTaskRegistered = false;
        }
    }


    protected void onAddedInternal() {
    }

    protected void onRemovedInternal() {
    }

    protected void onDisabledInternal() {
    }

    protected void onEnabledInternal() {
    }

    public final void onThemeChanged() {
        this.themeChangedListener.call(Runnable::run, Runnable::run, this::onThemeChangedInternal);
    }

    protected void onThemeChangedInternal() {
    }

    public final void onFocusGained() {
        this.focusGainedListener.callVoid(NullaryVoidListener::accept, Runnable::run, this::onFocusGainedInternal);
    }

    protected void onFocusGainedInternal() {
    }

    public final void onFocusLost() {
        this.focusLostListener.callVoid(NullaryVoidListener::accept, Runnable::run, this::onFocusLostInternal);
    }

    protected void onFocusLostInternal() {
    }

    public final boolean onKeyDown(final KeyEvent event) {
        if (!this.capabilities.keyboardInput) return false;
        if (this.disabled.get()) return false;
        return this.keyDownListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event),
                (listener, handled) -> listener.accept(event, handled),
                () -> this.onKeyDownInternal(event)
        );
    }

    protected boolean onKeyDownInternal(final KeyEvent event) {
        return false;
    }

    public final boolean onKeyUp(final KeyEvent event) {
        if (!this.capabilities.keyboardInput) return false;
        if (this.disabled.get()) return false;
        return this.keyUpListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event),
                (listener, handled) -> listener.accept(event, handled),
                () -> this.onKeyUpInternal(event)
        );
    }

    protected boolean onKeyUpInternal(final KeyEvent event) {
        return false;
    }

    public final boolean onCharTyped(final CharEvent event) {
        if (!this.capabilities.keyboardInput) return false;
        if (this.disabled.get()) return false;
        return this.charTypedListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event),
                (listener, handled) -> listener.accept(event, handled),
                () -> this.onCharTypedInternal(event)
        );
    }

    protected boolean onCharTypedInternal(final CharEvent event) {
        return false;
    }

    public final void onMouseEnter() {
        if (!this.capabilities.mouseHover) return;
        if (this.disabled.get()) return;
        this.hovered = true;
        this.mouseEnterListener.callVoid(NullaryVoidListener::accept, this::onMouseEnterInternal);
    }

    protected void onMouseEnterInternal() {
    }

    public final void onMouseLeave() {
        if (!this.capabilities.mouseHover) return;
        if (this.disabled.get()) return;
        this.hovered = false;
        this.mouseLeaveListener.callVoid(NullaryVoidListener::accept, this::onMouseLeaveInternal);
    }

    protected void onMouseLeaveInternal() {
    }

    public final boolean onMouseDown(final MouseButtonEvent event, final Size size) {
        if (!this.capabilities.mouseInput) return false;
        if (this.disabled.get()) return false;
        boolean handled = this.mouseDownListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event, size),
                (listener, returnValue) -> listener.accept(event, size, returnValue),
                () -> this.onMouseDownInternal(event, size)
        );
        // Only handled mouse down events are followed by a mouse up event
        if (handled && !this.disabled.get() && this.rivet != null) this.pressedButtons.add(event.button());
        return handled;
    }

    protected boolean onMouseDownInternal(final MouseButtonEvent event, final Size size) {
        return true;
    }

    public final boolean onMouseUp(final MouseButtonEvent event, final Size size) {
        if (!this.capabilities.mouseInput) return false;
        if (this.disabled.get()) return false;
        try {
            return this.mouseUpListener.callWithReturnValue(
                    (listener, ctx) -> listener.accept(ctx, event, size),
                    (listener, handled) -> listener.accept(event, size, handled),
                    () -> this.onMouseUpInternal(event, size)
            );
        } finally {
            this.pressedButtons.remove(event.button());
        }
    }

    protected boolean onMouseUpInternal(final MouseButtonEvent event, final Size size) {
        return true;
    }

    public final boolean onMouseMove(final MouseMoveEvent event, final Size size) {
        if (!this.capabilities.mouseHover) return false;
        if (this.disabled.get()) return false;
        return this.mouseMoveListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event, size),
                (listener, handled) -> listener.accept(event, size, handled),
                () -> this.onMouseMoveInternal(event, size)
        );
    }

    protected boolean onMouseMoveInternal(final MouseMoveEvent event, final Size size) {
        return true;
    }

    public final boolean onMouseScroll(final MouseScrollEvent event, final Size size) {
        if (!this.capabilities.mouseInput) return false;
        if (this.disabled.get()) return false;
        return this.mouseScrollListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event, size),
                (listener, handled) -> listener.accept(event, size, handled),
                () -> this.onMouseScrollInternal(event, size)
        );
    }

    protected boolean onMouseScrollInternal(final MouseScrollEvent event, final Size size) {
        return false;
    }

    public final boolean onDrop(final DropEvent event, final Size size) {
        if (!this.capabilities.dragAndDrop) return false;
        if (this.disabled.get()) return false;
        return this.dropListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event, size),
                () -> this.onDropInternal(event, size)
        );
    }

    protected boolean onDropInternal(final DropEvent event, final Size size) {
        return false;
    }

    public final boolean onDragOver(final DragOverEvent event, final Size size) {
        if (!this.capabilities.dragAndDrop) return false;
        if (this.disabled.get()) return false;
        return this.dragOverListener.callWithReturnValue(
                (listener, ctx) -> listener.accept(ctx, event, size),
                () -> this.onDragOverInternal(event, size)
        );
    }

    protected boolean onDragOverInternal(final DragOverEvent event, final Size size) {
        return false;
    }

    public final void onDragLeave() {
        if (!this.capabilities.dragAndDrop) return;
        if (this.disabled.get()) return;
        this.dragLeaveListener.callVoid(NullaryVoidListener::accept, this::onDragLeaveInternal);
    }

    protected void onDragLeaveInternal() {
    }

    public final void updatePosition() {
        if (!this.positionUpdateListener.isEmpty()) {
            Rectangle absoluteBounds = null;
            for (PositionUpdateListener listener : this.positionUpdateListener.listeners()) {
                if (listener.trackPosition.getAsBoolean()) {
                    if (absoluteBounds == null) absoluteBounds = this.absoluteBounds();
                    listener.check(absoluteBounds);
                }
            }
        }
    }

    public final void render(final Renderer renderer, final Size size, final Rectangle visibleArea) {
        this.updatePosition();
        this.renderInternal(renderer, size, visibleArea);
    }

    protected void renderInternal(final Renderer renderer, final Size size, final Rectangle visibleArea) {
    }

    public final Size idealSize(@Nullable final Size constraints) {
        int version = this.layoutVersion.get();
        IdealSizeEntry latest = this.latestIdealSize;
        if (latest != null && latest.matches(version, constraints)) {
            return latest.result;
        }
        IdealSizeEntry previous = this.previousIdealSize;
        if (previous != null && previous.matches(version, constraints)) {
            this.previousIdealSize = latest;
            this.latestIdealSize = previous;
            return previous.result;
        }

        Size result = this.idealSizeInternal(constraints);
        this.previousIdealSize = latest;
        this.latestIdealSize = new IdealSizeEntry(version, constraints, result);
        return result;
    }

    protected abstract Size idealSizeInternal(@Nullable final Size constraints);

    public final void layout(final Size size) {
        int version = this.layoutVersion.get();
        if (version == this.arrangedVersion && size.equals(this.arrangedSize)) return;

        this.layoutInternal(size);
        this.arrangedVersion = version;
        this.arrangedSize = size;
    }

    protected void layoutInternal(final Size size) {
    }


    @Getter
    @Setter
    @Accessors(fluent = true, chain = true, makeFinal = true)
    public static final class Capabilities {
        private boolean keyboardInput = true;
        private boolean mouseInput = true;
        private boolean mouseHover = true;
        private boolean dragAndDrop = true;

        public boolean hasAny() {
            return this.keyboardInput || this.mouseInput || this.mouseHover || this.dragAndDrop;
        }

        public Capabilities all(final boolean value) {
            this.keyboardInput = value;
            this.mouseInput = value;
            this.mouseHover = value;
            this.dragAndDrop = value;
            return this;
        }
    }

    private record IdealSizeEntry(int version, @Nullable Size constraints, Size result) {
        private boolean matches(final int version, @Nullable final Size constraints) {
            return this.version == version && Objects.equals(this.constraints, constraints);
        }
    }

    @RequiredArgsConstructor
    public static final class PositionUpdateListener {
        private final BooleanSupplier trackPosition;
        private final Consumer<Rectangle> updatePosition;
        private Rectangle lastPosition;

        public PositionUpdateListener(final Consumer<Rectangle> updatePosition) {
            this.trackPosition = () -> true;
            this.updatePosition = updatePosition;
        }

        private void check(final Rectangle absoluteBounds) {
            if (this.lastPosition == null || !this.lastPosition.equals(absoluteBounds)) {
                this.lastPosition = absoluteBounds;
                this.updatePosition.accept(absoluteBounds);
            }
        }
    }

}
