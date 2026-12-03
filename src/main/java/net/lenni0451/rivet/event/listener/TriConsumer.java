package net.lenni0451.rivet.event.listener;

public interface TriConsumer<T, U, V> {

    void accept(final T t, final U u, final V v);

}
