package org.opentrafficsim.editor;

import java.util.Objects;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventType;
import org.djutils.event.LocalEventProducer;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.editor.listeners.Subscriptions;

/**
 * Canonical selection model for editor tree/attributes/navigation state.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class EditorSelectionModel extends LocalEventProducer implements EventListener
{

    /** Event fired when canonical selection changed. */
    public static final EventType SELECTION_CHANGED = new EventType("EDITOR_SELECTION_CHANGED",
            new MetaData("Editor selection changed", "Tree selection/attribute/coupling changed.",
                    new ObjectDescriptor("selection", "Selection snapshot", SelectionSnapshot.class)));

    /** Selected node in the tree. */
    private XsdTreeNode selectedNode;

    /** Selected attribute in the attributes table. */
    private String selectedAttribute;

    /** Coupled node for navigation. */
    private XsdTreeNode coupledNavigationNode;

    /** Node from which coupling was derived. */
    private XsdTreeNode coupledFromNode;

    /** Attribute from which coupling was derived, or {@code null}. */
    private String coupledFromAttribute;

    /** Subscription to updates of the currently selected node. */
    private AutoCloseable selectedNodeSubscription;

    /**
     * Sets selected node and clears selected attribute.
     * @param node selected node, may be {@code null}
     */
    public void setSelectedNode(final XsdTreeNode node)
    {
        // Force notification for explicit tree-selection actions to resynchronize dependent views.
        setSelection(node, null, true);
    }

    /**
     * Sets selected attribute for the currently selected node.
     * @param attribute selected attribute name, may be {@code null}
     */
    public void setSelectedAttribute(final String attribute)
    {
        setSelection(this.selectedNode, attribute, false);
    }

    /**
     * Sets full selection state.
     * @param node selected node, may be {@code null}
     * @param attribute selected attribute name, may be {@code null}
     */
    public void setSelection(final XsdTreeNode node, final String attribute)
    {
        setSelection(node, attribute, false);
    }

    /**
     * Sets full selection state.
     * @param node selected node, may be {@code null}
     * @param attribute selected attribute name, may be {@code null}
     * @param forceNotify whether to notify listeners even if the snapshot did not change
     */
    private void setSelection(final XsdTreeNode node, final String attribute, final boolean forceNotify)
    {
        String normalizedAttribute = normalizeAttribute(node, attribute);
        boolean nodeChanged = this.selectedNode != node;
        boolean attributeChanged = !Objects.equals(this.selectedAttribute, normalizedAttribute);
        if (!nodeChanged && !attributeChanged && !forceNotify)
        {
            return;
        }
        this.selectedNode = node;
        this.selectedAttribute = normalizedAttribute;
        if (nodeChanged)
        {
            rebindSelectedNodeSubscription();
        }
        updateCouplingAndFireIfChanged(forceNotify);
    }

    /**
     * Clears selection.
     */
    public void clearSelection()
    {
        setSelection(null, null);
    }

    /**
     * Returns current selection snapshot.
     * @return selection snapshot
     */
    public SelectionSnapshot getSelectionSnapshot()
    {
        return new SelectionSnapshot(this.selectedNode, this.selectedAttribute, this.coupledNavigationNode,
                this.coupledFromNode, this.coupledFromAttribute);
    }

    @Override
    public void notify(final Event event)
    {
        if (this.selectedNode == null)
        {
            return;
        }
        Object[] content = (Object[]) event.getContent();
        if (content[0] != this.selectedNode)
        {
            return;
        }
        if (event.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED) || event.getType().equals(XsdTreeNode.VALUE_CHANGED))
        {
            updateCouplingAndFireIfChanged(false);
        }
    }

    /**
     * Updates coupling fields and fires a change event when any field changed.
     * @param forceNotify force notification
     */
    private void updateCouplingAndFireIfChanged(final boolean forceNotify)
    {
        SelectionSnapshot before = getSelectionSnapshot();
        this.coupledNavigationNode = null;
        this.coupledFromNode = null;
        this.coupledFromAttribute = null;
        if (this.selectedNode != null)
        {
            if (this.selectedAttribute != null)
            {
                int index = this.selectedNode.getAttributeIndexByName(this.selectedAttribute);
                if (index >= 0)
                {
                    this.coupledNavigationNode = this.selectedNode.getCoupledNodeAttribute(index).orElse(null);
                    this.coupledFromNode = this.selectedNode;
                    this.coupledFromAttribute = this.selectedAttribute;
                }
            }
            else if (this.selectedNode.isIdentifiable())
            {
                this.coupledNavigationNode = this.selectedNode.getCoupledNodeAttribute("Id").orElse(null);
                this.coupledFromNode = this.selectedNode;
            }
            else if (this.selectedNode.isEditable())
            {
                this.coupledNavigationNode = this.selectedNode.getCoupledNodeValue().orElse(null);
                this.coupledFromNode = this.selectedNode;
            }
        }
        SelectionSnapshot after = getSelectionSnapshot();
        if (forceNotify || !after.equals(before))
        {
            fireEvent(SELECTION_CHANGED, after);
        }
    }

    /**
     * Rebinds listeners to the currently selected node.
     */
    private void rebindSelectedNodeSubscription()
    {
        closeSelectedNodeSubscription();
        if (this.selectedNode != null)
        {
            this.selectedNodeSubscription =
                    Subscriptions.node(this.selectedNode, this, XsdTreeNode.ATTRIBUTE_CHANGED, XsdTreeNode.VALUE_CHANGED);
        }
    }

    /**
     * Closes selected-node subscription.
     */
    private void closeSelectedNodeSubscription()
    {
        if (this.selectedNodeSubscription == null)
        {
            return;
        }
        try
        {
            this.selectedNodeSubscription.close();
        }
        catch (Exception exception)
        {
            // ignore close failures during rebinding
        }
        this.selectedNodeSubscription = null;
    }

    /**
     * Normalizes selected attribute for a selected node.
     * @param node selected node
     * @param attribute selected attribute
     * @return normalized attribute, or {@code null}
     */
    private static String normalizeAttribute(final XsdTreeNode node, final String attribute)
    {
        if (node == null || attribute == null)
        {
            return null;
        }
        return node.getAttributeIndexByName(attribute) >= 0 ? attribute : null;
    }

    /**
     * Immutable selection payload.
     * @param selectedNode selected tree node
     * @param selectedAttribute selected attribute name
     * @param coupledNavigationNode coupled navigation target node
     * @param coupledFromNode node from which coupling was derived
     * @param coupledFromAttribute attribute from which coupling was derived
     */
    public record SelectionSnapshot(XsdTreeNode selectedNode, String selectedAttribute,
            XsdTreeNode coupledNavigationNode, XsdTreeNode coupledFromNode, String coupledFromAttribute)
    {
        // immutable payload
    }

}
