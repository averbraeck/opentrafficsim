package org.opentrafficsim.editor.decoration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

import org.djutils.event.Event;
import org.djutils.immutablecollections.ImmutableArrayList;
import org.djutils.immutablecollections.ImmutableList;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;
import org.opentrafficsim.editor.listeners.NodeBinding;
import org.opentrafficsim.editor.listeners.Subscriptions;

/**
 * General implementation of node decorators, such as validators and string functions, that also need to trigger on changed
 * attributes. This class will listen to events of the editor, and trigger on nodes being created, or attributes being changed.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public abstract class AbstractNodeDecoratorAttribute extends AbstractNodeDecoratorRemove
{

    /** Attributes to trigger on. */
    private final ImmutableList<String> attributes;

    /** Per-node owned listener bindings for accepted nodes. */
    private final Map<XsdTreeNode, NodeBinding> nodeBindings = new LinkedHashMap<>();

    /**
     * Constructor.
     * @param editor editor.
     * @param predicate predicate to accept nodes that should have this decorator.
     * @param attributes attributes to trigger on.
     */
    public AbstractNodeDecoratorAttribute(final OtsEditor editor, final Predicate<XsdTreeNode> predicate,
            final String... attributes)
    {
        super(editor, predicate);
        this.attributes = new ImmutableArrayList<>(Arrays.asList(attributes));
    }

    @Override
    public void notify(final Event event)
    {
        super.notify(event); // NEW_FILE -> NODE_CREATED + NODE_REMOVED, NODE_CREATED/REMOVED -> notifyCreated/Removed()
        if (event.getType().equals(XsdTreeNodeRoot.NODE_CREATED))
        {
            // NODE_CREATED -> ATTRIBUTE_CHANGED
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            if (acceptNode(node))
            {
                final NodeBinding binding = new NodeBinding(node);
                binding.add(Subscriptions.node(node, this, XsdTreeNode.ATTRIBUTE_CHANGED));
                this.nodeBindings.put(node, binding);
            }
        }
        else if (event.getType().equals(OtsEditor.NEW_FILE))
        {
            // NEW_FILE -> clear node bindings
            new ArrayList<>(this.nodeBindings.values()).forEach(Subscriptions::closeQuietly);
            this.nodeBindings.clear();
        }
        else if (event.getType().equals(XsdTreeNodeRoot.NODE_REMOVED))
        {
            // NODE_REMOVED -> clear node binding
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            final NodeBinding binding = this.nodeBindings.remove(node);
            if (binding != null)
            {
                binding.close();
            }
        }
        else if (event.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED))
        {
            // ATTRIBUTE_CHANGED -> notifyAttributeChanged()
            Object[] content = (Object[]) event.getContent();
            String attribute = (String) content[1];
            if (AbstractNodeDecoratorAttribute.this.attributes.contains(attribute))
            {
                notifyAttributeChanged((XsdTreeNode) content[0], attribute);
            }
        }
    }

    /**
     * Returns the attributes.
     * @return attributes
     */
    public ImmutableList<String> getAttributes()
    {
        return this.attributes;
    }

    @Override
    public void notifyCreated(final XsdTreeNode node)
    {
        // no-op default; this is an attribute listener
    }

    @Override
    public void notifyRemoved(final XsdTreeNode node)
    {
        // no-op default; this is an attribute listener
    }

    /**
     * Notified when an attribute has changed.
     * @param node node on which the attribute was changed.
     * @param attribute attribute that has changed.
     */
    public abstract void notifyAttributeChanged(XsdTreeNode node, String attribute);

}
