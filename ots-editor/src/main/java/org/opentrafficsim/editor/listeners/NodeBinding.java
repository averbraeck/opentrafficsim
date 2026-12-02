package org.opentrafficsim.editor.listeners;

import org.djutils.event.EventListener;
import org.djutils.event.EventProducer;
import org.djutils.event.EventType;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.listeners.RebindableSubscriptions.Rebindable;

/**
 * Generic per-node binding that owns deterministic listener lifecycle for a node and its dependent sources.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class NodeBinding implements AutoCloseable
{

    /** Bound node. */
    private final XsdTreeNode node;

    /** Owned subscriptions. */
    private final Subscriptions subscriptions = new Subscriptions();

    /** Owned rebindable subscriptions. */
    private final RebindableSubscriptions rebindables = new RebindableSubscriptions();

    /**
     * Constructor.
     * @param node bound node
     */
    public NodeBinding(final XsdTreeNode node)
    {
        Throw.whenNull(node, "node");
        this.node = node;
        this.subscriptions.add(this.rebindables);
    }

    /**
     * Returns bound node.
     * @return bound node
     */
    public XsdTreeNode getNode()
    {
        return this.node;
    }

    /**
     * Adds an owned subscription.
     * @param subscription subscription handle
     */
    public void add(final AutoCloseable subscription)
    {
        this.subscriptions.add(subscription);
    }

    /**
     * Adds an owned rebindable subscription.
     * @param subscription rebindable subscription
     */
    public void addRebindable(final Rebindable subscription)
    {
        this.rebindables.addRebindable(subscription);
    }

    /**
     * Rebinds all owned rebindable subscriptions.
     */
    public void rebind()
    {
        this.rebindables.rebind();
    }

    /**
     * Adds a direct event subscription on a source.
     * @param source source producer
     * @param type event type
     * @param listener listener
     */
    public void on(final EventProducer source, final EventType type, final EventListener listener)
    {
        add(Subscriptions.on(source, type, listener));
    }

    @Override
    public void close()
    {
        this.subscriptions.close();
    }

}
