package org.opentrafficsim.editor.listeners;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import org.djutils.event.EventProducer;
import org.djutils.event.EventListener;
import org.djutils.event.EventType;
import org.djutils.event.reference.ReferenceType;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.editor.XsdTreeNode;

/**
 * Extension of {@link Subscriptions} with registrations whose source can change. A {@link Rebindable} keeps its handle while
 * the source may be replaced; calling {@link #rebind} releases the old listener registration and registers again on the current
 * source.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class RebindableSubscriptions extends Subscriptions
{

    /** Rebindable registrations. */
    private final List<Rebindable> rebindables = new ArrayList<>();

    /**
     * Adds a rebindable registration. The registration is also added to the underlying {@link Subscriptions}, so closing this
     * object releases it.
     * @param subscription rebindable registration
     * @return the registration, for use as a handle
     */
    public Rebindable addRebindable(final Rebindable subscription)
    {
        Throw.whenNull(subscription, "subscription");
        Throw.when(subscription.closed, IllegalStateException.class, "Rebindable has been closed.");
        Throw.when(subscription.owner != null, IllegalStateException.class, "Rebindable has already been added.");
        super.add(subscription);
        subscription.owner = this;
        this.rebindables.add(subscription);
        return subscription;
    }

    /**
     * Rebinds all rebindable registrations to the sources currently returned by their suppliers.
     */
    public void rebind()
    {
        for (Rebindable rebindable : new ArrayList<>(this.rebindables))
        {
            rebindable.rebind();
        }
    }

    @Override
    public void close()
    {
        try
        {
            super.close();
        }
        finally
        {
            this.rebindables.clear();
        }
    }

    /**
     * Creates a rebindable registration using weak references.
     * @param source supplier of the current source, may return {@code null} for unbound
     * @param listener listener
     * @param types event types
     * @return rebindable registration
     */
    public static Rebindable rebindable(final Supplier<? extends EventProducer> source, final EventListener listener,
            final EventType... types)
    {
        return rebindable(source, listener, ReferenceType.WEAK, types);
    }

    /**
     * Creates a rebindable registration.
     * @param source supplier of the current source, may return {@code null} for unbound
     * @param listener listener
     * @param referenceType reference type
     * @param types event types
     * @return rebindable registration
     */
    public static Rebindable rebindable(final Supplier<? extends EventProducer> source, final EventListener listener,
            final ReferenceType referenceType, final EventType... types)
    {
        return create(source, listener, referenceType, false, types);
    }

    /**
     * Creates a rebindable registration that listens within the source subtree, using weak references. This includes the source
     * node itself and nodes created later within its subtree.
     * @param source supplier of the current source, may return {@code null} for unbound
     * @param listener listener
     * @param types event types
     * @return rebindable registration
     */
    public static Rebindable rebindableSubtree(final Supplier<? extends XsdTreeNode> source, final EventListener listener,
            final EventType... types)
    {
        return create(source, listener, ReferenceType.WEAK, true, types);
    }

    /**
     * Validates the arguments and creates a registration.
     * @param source supplier of the current source, may return {@code null} for unbound
     * @param listener listener
     * @param referenceType reference type
     * @param subtree whether to listen to the subtree of the source
     * @param types event types
     * @return rebindable registration
     */
    private static Rebindable create(final Supplier<? extends EventProducer> source, final EventListener listener,
            final ReferenceType referenceType, final boolean subtree, final EventType... types)
    {
        Throw.whenNull(source, "source");
        Throw.whenNull(listener, "listener");
        Throw.whenNull(referenceType, "referenceType");
        Throw.whenNull(types, "types");
        Throw.when(types.length == 0, IllegalArgumentException.class, "At least one event type is required.");
        EventType[] eventTypes = Arrays.copyOf(types, types.length);
        for (EventType type : eventTypes)
        {
            Throw.whenNull(type, "eventType");
        }
        return new Rebindable(source, listener, referenceType, subtree, eventTypes);
    }

    /**
     * Listener registration that registers on the source returned by a supplier, and can be rebound to another source. Closing
     * a registration that was added to a {@link RebindableSubscriptions} also removes it from that registry.
     */
    public static final class Rebindable implements AutoCloseable
    {

        /** Registry to which this registration was added, or {@code null}. */
        private RebindableSubscriptions owner;

        /** Supplier of the current source. */
        private final Supplier<? extends EventProducer> source;

        /** Listener. */
        private final EventListener listener;

        /** Reference type. */
        private final ReferenceType referenceType;

        /** Event types. */
        private final EventType[] types;

        /** Whether to listen within the source subtree. */
        private final boolean subtree;

        /** Current listener registration, or {@code null} when unbound. */
        private AutoCloseable binding;

        /** Whether this registration has been closed. */
        private boolean closed;

        /**
         * Constructor.
         * @param source supplier of the current source
         * @param listener listener
         * @param referenceType reference type
         * @param subtree whether to listen within the source subtree
         * @param types event types
         */
        private Rebindable(final Supplier<? extends EventProducer> source, final EventListener listener,
                final ReferenceType referenceType, final boolean subtree, final EventType[] types)
        {
            this.source = source;
            this.listener = listener;
            this.referenceType = referenceType;
            this.subtree = subtree;
            this.types = types;
        }

        /**
         * Rebinds this registration to the current source.
         */
        public void rebind()
        {
            if (this.closed)
            {
                return;
            }
            Subscriptions.closeQuietly(this.binding);
            this.binding = null;
            EventProducer producer = this.source.get();
            if (producer != null)
            {
                this.binding = this.bind(producer);
            }
        }

        /**
         * Registers the listener on a source, either directly or within its subtree.
         * @param producer source
         * @return handle that removes all listener registrations
         */
        private AutoCloseable bind(final EventProducer producer)
        {
            if (this.subtree)
            {
                return Subscriptions.subtree((XsdTreeNode) producer, this.listener, this.types);
            }
            List<AutoCloseable> handles = new ArrayList<>();
            for (EventType type : this.types)
            {
                handles.add(Subscriptions.on(producer, type, this.listener, this.referenceType));
            }
            return () ->
            {
                OtsRuntimeException failure = null;
                for (AutoCloseable handle : handles)
                {
                    try
                    {
                        handle.close();
                    }
                    catch (Exception exception)
                    {
                        if (failure == null)
                        {
                            failure = new OtsRuntimeException("Unexpected exception while closing subscription.", exception);
                        }
                        else
                        {
                            failure.addSuppressed(exception);
                        }
                    }
                }
                if (failure != null)
                {
                    throw failure;
                }
            };
        }

        @Override
        public void close()
        {
            if (this.closed)
            {
                return;
            }
            this.closed = true;
            if (this.owner != null)
            {
                this.owner.rebindables.remove(this);
            }
            Subscriptions.closeQuietly(this.binding);
            this.binding = null;
        }

    }

}
