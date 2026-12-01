package net.lenni0451.rivet.event;

import lombok.RequiredArgsConstructor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

@RequiredArgsConstructor
public final class ListenerList<I> {

    private final List<I> listeners = new CopyOnWriteArrayList<>();
    @Nullable
    private final EmptyStateListener emptyStateListener;

    public ListenerList() {
        this(null);
    }

    public List<I> listeners() {
        return List.copyOf(this.listeners);
    }

    public boolean isEmpty() {
        return this.listeners.isEmpty();
    }

    public ListenerList<I> add(final I listener) {
        if (this.emptyStateListener == null) {
            this.listeners.add(listener);
        } else {
            synchronized (this.listeners) {
                boolean wasEmpty = this.listeners.isEmpty();
                this.listeners.add(listener);
                if (wasEmpty) {
                    this.emptyStateListener.handle(false);
                }
            }
        }
        return this;
    }

    public ListenerList<I> remove(final I listener) {
        if (this.emptyStateListener == null) {
            this.listeners.remove(listener);
        } else {
            synchronized (this.listeners) {
                if (this.listeners.remove(listener) && this.listeners.isEmpty()) {
                    this.emptyStateListener.handle(true);
                }
            }
        }
        return this;
    }

    public void call(final Consumer<I> invoker) {
        if (this.isEmpty()) return;

        for (I listener : this.listeners) {
            invoker.accept(listener);
        }
    }

    public void callVoid(final BiConsumer<I, VoidMethodContext> invoker, final Runnable code) {
        if (this.isEmpty()) {
            code.run();
            return;
        }

        VoidMethodContext context = new VoidMethodContext();
        for (I listener : this.listeners) {
            invoker.accept(listener, context);
            if (context.cancelled() && context.cancelPropagation()) {
                break;
            }
        }
        if (!context.cancelled()) {
            code.run();
        }
    }

    public <R> R callWithReturnValue(final BiConsumer<I, ReturnableMethodContext<R>> invoker, final Supplier<R> code) {
        if (this.isEmpty()) return code.get();

        ReturnableMethodContext<R> context = new ReturnableMethodContext<>();
        for (I listener : this.listeners) {
            invoker.accept(listener, context);
            if (context.cancelled() && context.cancelPropagation()) {
                break;
            }
        }
        if (context.cancelled()) {
            return context.returnValue();
        } else {
            return code.get();
        }
    }


    @FunctionalInterface
    public interface EmptyStateListener {
        void handle(final boolean empty);
    }

}
