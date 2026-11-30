package org.opentrafficsim.editor.extensions.map;

import org.djutils.eval.Eval;
import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventType;
import org.djutils.event.LocalEventProducer;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.editor.EvalWrapper;
import org.opentrafficsim.editor.EvalWrapper.EvalListener;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.listeners.Subscriptions;

/**
 * Generic implementation to listen to any changes under a node, including its own attributes and activation status. All events
 * are forwarded in to a CHANGE_EVENT. This includes the case where {@link Eval} is updated.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class ChangeListener extends LocalEventProducer implements EventListener, EvalListener
{

    /** Event that any change happened to the main node or anything under it. */
    public static final EventType CHANGE_EVENT = new EventType("CHANGEEVENT", new MetaData("Change event",
            "When any element under a node has changed", new ObjectDescriptor("Node", "Main node", XsdTreeNode.class)));

    /** Event types on accepted nodes that constitute a change. */
    private static final EventType[] NODE_EVENT_TYPES = {XsdTreeNode.ACTIVATION_CHANGED, XsdTreeNode.ATTRIBUTE_CHANGED,
            XsdTreeNode.MOVED, XsdTreeNode.OPTION_CHANGED, XsdTreeNode.VALUE_CHANGED};

    /** Subscriptions to nodes and root lifecycle events. */
    private final Subscriptions subscriptions = new Subscriptions();

    /** Main node, under which elements are located. */
    private final XsdTreeNode node;

    /** Expression evaluator wrapper. */
    private final EvalWrapper eval;

    /**
     * Constructor.
     * @param node node of the layout, either in definitions or under a link.
     * @param eval evaluator wrapper.
     */
    public ChangeListener(final XsdTreeNode node, final EvalWrapper eval)
    {
        this.node = node;
        this.eval = eval;
        this.subscriptions.add(Subscriptions.subtree(node, this::isAcceptedNode, this, NODE_EVENT_TYPES));
        this.subscriptions.add(Subscriptions.created(node, this::isAcceptedDescendant, (eventNode) -> fireChange()));
        this.subscriptions.add(Subscriptions.removed(node, this::isAcceptedDescendant, (eventNode) -> fireChange()));
        this.subscriptions.add(Subscriptions.eval(eval, this));
    }

    /**
     * Destroy this listener and remove all listeners.
     */
    public void destroy()
    {
        this.subscriptions.close();
        removeAllListeners();
    }

    @Override
    public void notify(final Event event)
    {
        if (!CHANGE_EVENT.equals(event.getType()))
        {
            fireChange();
        }
    }

    @Override
    public void evalChanged()
    {
        fireChange();
    }

    /**
     * Notify listeners that the data represented by this listener has changed. Subclasses can override this to update their own
     * state before listeners are notified.
     */
    protected void fireChange()
    {
        fireEvent(CHANGE_EVENT, this.node);
    }

    /**
     * Returns a current valid evaluator.
     * @return evaluator.
     */
    protected Eval getEval()
    {
        return this.eval.get();
    }

    /**
     * Returns whether a node in the subtree is listened to. The main node is always listened to.
     * @param xsdNode node to check
     * @return whether the node is listened to
     */
    private boolean isAcceptedNode(final XsdTreeNode xsdNode)
    {
        return xsdNode == this.node || !canBeIgnored(xsdNode);
    }

    /**
     * Returns whether a created or removed descendant of the main node constitutes a change.
     * @param xsdNode node to check
     * @return whether the node constitutes a change
     */
    private boolean isAcceptedDescendant(final XsdTreeNode xsdNode)
    {
        return xsdNode != this.node && !canBeIgnored(xsdNode);
    }

    /**
     * Returns whether the node may be ignored. This can be overridden by subclasses.
     * @param xsdNode node.
     * @return whether the node may be ignored.
     */
    protected boolean canBeIgnored(final XsdTreeNode xsdNode)
    {
        return false;
    }

    /**
     * Returns the main node.
     * @return main node.
     */
    public XsdTreeNode getNode()
    {
        return this.node;
    }

}
