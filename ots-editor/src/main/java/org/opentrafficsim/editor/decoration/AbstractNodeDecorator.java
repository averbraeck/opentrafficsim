package org.opentrafficsim.editor.decoration;

import java.util.function.Predicate;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.reference.ReferenceType;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;
import org.opentrafficsim.editor.listeners.RebindableSubscriptions;
import org.opentrafficsim.editor.listeners.RebindableSubscriptions.Rebindable;
import org.opentrafficsim.editor.listeners.Subscriptions;

/**
 * General implementation of node decorators, such as validators and string functions. This class will listen to events of the
 * editor, and triggers on nodes being created.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public abstract class AbstractNodeDecorator implements EventListener
{

    /** Predicate to accept nodes that should have this attribute decorator. */
    private final Predicate<XsdTreeNode> predicate;

    /** Root. */
    private XsdTreeNodeRoot root;

    /** Rebindable for NODE_CREATED events on the current root. */
    private final Rebindable rootCreatedRebindable;

    /**
     * Constructor.
     * @param editor editor.
     * @param predicate predicate to accept nodes that should have this decorator.
     */
    public AbstractNodeDecorator(final OtsEditor editor, final Predicate<XsdTreeNode> predicate)
    {
        this.predicate = predicate;
        this.rootCreatedRebindable =
                RebindableSubscriptions.rebindable(() -> this.root, this, ReferenceType.STRONG, XsdTreeNodeRoot.NODE_CREATED);
        Subscriptions.on(editor, OtsEditor.NEW_FILE, this, ReferenceType.STRONG);
    }

    /**
     * Returns the root.
     * @return root
     */
    public XsdTreeNodeRoot getRoot()
    {
        return this.root;
    }

    /**
     * Accept node by internal predicate.
     * @param node node to accept
     * @return whether the node should be accepted for this decorator
     */
    protected boolean acceptNode(final XsdTreeNode node)
    {
        return this.predicate.test(node);
    }

    @Override
    public void notify(final Event event)
    {
        if (event.getType().equals(OtsEditor.NEW_FILE))
        {
            this.root = (XsdTreeNodeRoot) event.getContent();
            this.rootCreatedRebindable.rebind();
        }
        else if (event.getType().equals(XsdTreeNodeRoot.NODE_CREATED))
        {
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            if (acceptNode(node))
            {
                notifyCreated(node);
            }
        }
    }

    /**
     * Notified when a node has been created.
     * @param node created node.
     */
    public abstract void notifyCreated(XsdTreeNode node);

}
