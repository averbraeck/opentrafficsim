package org.opentrafficsim.editor.decoration;

import java.util.function.Predicate;

import org.djutils.event.Event;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;
import org.opentrafficsim.editor.listeners.RebindableSubscriptions;
import org.opentrafficsim.editor.listeners.RebindableSubscriptions.Rebindable;

/**
 * General implementation of node decorators, such as validators and string functions, that also need to trigger on removed
 * nodes. This class will listen to events of the editor, and trigger on nodes being created and removed.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public abstract class AbstractNodeDecoratorRemove extends AbstractNodeDecorator
{

    /** Subscription to NODE_REMOVED on current root. */
    private Rebindable rootRemovedSubscription;

    /**
     * Constructor.
     * @param editor editor.
     * @param predicate predicate to accept nodes that should have this decorator.
     */
    public AbstractNodeDecoratorRemove(final OtsEditor editor, final Predicate<XsdTreeNode> predicate)
    {
        super(editor, predicate);
        this.rootRemovedSubscription = RebindableSubscriptions.rebindable(() -> getRoot(), this, XsdTreeNodeRoot.NODE_REMOVED);
    }

    @Override
    public void notify(final Event event)
    {
        super.notify(event); // NEW_FILE -> NODE_CREATED and NODE_CREATED -> notifyCreated()
        if (event.getType().equals(OtsEditor.NEW_FILE))
        {
            // super.notify(event); has set new root
            this.rootRemovedSubscription.rebind();
        }
        else if (event.getType().equals(XsdTreeNodeRoot.NODE_REMOVED))
        {
            // NODE_REMOVED -> notifyRemoved()
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            if (acceptNode(node))
            {
                notifyRemoved(node);
            }
        }
    }

    /**
     * Notified when a node has been removed.
     * @param node removed node.
     */
    public abstract void notifyRemoved(XsdTreeNode node);

}
