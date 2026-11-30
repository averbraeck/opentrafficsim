package org.opentrafficsim.editor.listeners;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import org.djutils.event.EventListener;
import org.djutils.event.EventType;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.editor.EvalWrapper;
import org.opentrafficsim.editor.XsdPaths;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;

/**
 * Live reference to a node that is coupled by an attribute of an owner node, or that is set explicitly. The reference listens
 * to the owner attribute, evaluator changes, and root node creation and removal events. Listeners registered with
 * {@link #listen} are automatically rebound when the referenced node changes.
 * <p>
 * This class can resolve via input parameters to refer to an effective target node, unless the the node is explicitly set.
 * <p>
 * The initial resolution does not invoke the change callback. The callback is invoked with {@code null} when the reference is
 * cleared. Coupled nodes that are default input parameters are resolved through the evaluator to the node they refer to.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class CoupledNodeRef implements AutoCloseable
{

    /** Subscriptions, including registrations that follow the coupled and resolved nodes. */
    private final RebindableSubscriptions subscriptions = new RebindableSubscriptions();

    /** Root of the tree in which the referenced node lives. */
    private final XsdTreeNodeRoot root;

    /** Owner node of the reference attribute, or {@code null} for an explicit reference. */
    private final XsdTreeNode owner;

    /** Attribute of the owner that contains the reference, or {@code null} for an explicit reference. */
    private final String attribute;

    /** Evaluator used to resolve default input parameter nodes and observe parameter changes. */
    private final EvalWrapper eval;

    /** Invoked when the resolved node changes. */
    private final Consumer<XsdTreeNode> onReferenceChanged;

    /** Raw node coupled by the owner attribute, or the explicitly set node. */
    private XsdTreeNode coupledNode;

    /** Resolved node that is exposed by this reference. */
    private XsdTreeNode resolvedNode;

    /** Whether the reference is still resolving its initial node. */
    private boolean initializing = true;

    /** Whether this reference has been closed. */
    private boolean closed;

    /**
     * Constructor for a reference to the node coupled by an attribute of an owner node.
     * @param owner owner node
     * @param attribute reference attribute
     * @param eval evaluator for default input parameter expressions and parameter changes
     * @param onReferenceChanged invoked with the new node when the resolved node changes, with {@code null} when cleared
     */
    public CoupledNodeRef(final XsdTreeNode owner, final String attribute, final EvalWrapper eval,
            final Consumer<XsdTreeNode> onReferenceChanged)
    {
        Throw.whenNull(owner, "owner");
        Throw.whenNull(attribute, "attribute");
        Throw.whenNull(eval, "eval");
        Throw.whenNull(onReferenceChanged, "onReferenceChanged");
        this.root = owner.getRoot();
        this.owner = owner;
        this.attribute = attribute;
        this.eval = eval;
        this.onReferenceChanged = onReferenceChanged;
        initialize();
    }

    /**
     * Constructor for an explicitly set reference. Use {@link #set(XsdTreeNode)} to set the node.
     * @param root root of the tree in which the referenced node lives
     * @param onReferenceChanged invoked with the new node when the node changes, with {@code null} when cleared
     */
    public CoupledNodeRef(final XsdTreeNodeRoot root, final Consumer<XsdTreeNode> onReferenceChanged)
    {
        Throw.whenNull(root, "root");
        Throw.whenNull(onReferenceChanged, "onReferenceChanged");
        this.root = root;
        this.owner = null;
        this.attribute = null;
        this.eval = null;
        this.onReferenceChanged = onReferenceChanged;
        initialize();
    }

    /**
     * Initializes subscriptions and resolves the initial node. The initial resolution does not invoke the callback.
     */
    private void initialize()
    {
        this.subscriptions.add(Subscriptions.created(this.root, (node) -> true, (node) -> refresh()));
        this.subscriptions.add(Subscriptions.removed(this.root, (node) -> true, this::nodeRemoved));
        if (this.owner != null)
        {
            this.subscriptions.add(Subscriptions.node(this.owner, (event) ->
            {
                Object[] content = (Object[]) event.getContent();
                if (content.length > 1 && this.attribute.equals(content[1]))
                {
                    refresh();
                }
            }, XsdTreeNode.ATTRIBUTE_CHANGED));
            this.subscriptions.add(Subscriptions.eval(this.eval, () -> refresh()));
        }
        this.subscriptions.addRebindable(RebindableSubscriptions.rebindable(() -> this.coupledNode, (event) -> refresh(),
                XsdTreeNode.ATTRIBUTE_CHANGED));
        this.subscriptions.addRebindable(RebindableSubscriptions.rebindable(this::differentResolvedNode, (event) -> refresh(),
                XsdTreeNode.ATTRIBUTE_CHANGED));
        refresh();
        this.initializing = false;
    }

    /**
     * Returns the resolved node.
     * @return resolved node, or empty if there is none
     */
    public Optional<XsdTreeNode> get()
    {
        return Optional.ofNullable(this.resolvedNode);
    }

    /**
     * Sets the node of an explicitly set reference. Attribute-based references cannot be set.
     * @param node node, or {@code null} to clear the reference
     */
    public void set(final XsdTreeNode node)
    {
        checkOpen();
        Throw.when(this.owner != null, IllegalStateException.class, "Cannot set node on an attribute-based reference.");
        apply(node);
    }

    /**
     * Registers a listener on the referenced node. The listener is bound to a later node if the reference changes, and is
     * removed when the returned handle is closed or when this reference is closed.
     * @param type event type
     * @param listener listener
     * @return handle that removes the listener registration
     */
    public AutoCloseable listen(final EventType type, final EventListener listener)
    {
        checkOpen();
        Throw.whenNull(type, "type");
        Throw.whenNull(listener, "listener");
        return this.subscriptions.addRebindable(RebindableSubscriptions.rebindable(() -> this.resolvedNode, listener, type));
    }

    /**
     * Handles removal of a node from the tree.
     * @param node removed node
     */
    private void nodeRemoved(final XsdTreeNode node)
    {
        if (this.closed)
        {
            return;
        }
        if (Objects.equals(node, this.owner) || Objects.equals(node, this.coupledNode)
                || Objects.equals(node, this.resolvedNode))
        {
            apply(null);
        }
    }

    /**
     * Re-resolves the reference. Creation, node and evaluator listeners call this for changes that may affect resolution.
     */
    private void refresh()
    {
        if (this.closed)
        {
            return;
        }
        if (this.owner == null)
        {
            apply(this.coupledNode);
        }
        else
        {
            apply(this.owner.getCoupledNodeAttribute(this.attribute).orElse(null));
        }
    }

    /**
     * Applies a coupled node, rebinds listeners and notifies the owner when the resolved node changed.
     * @param newCoupledNode new coupled node, or {@code null} to clear the reference
     */
    private void apply(final XsdTreeNode newCoupledNode)
    {
        XsdTreeNode newResolvedNode = resolve(newCoupledNode);
        if (Objects.equals(this.coupledNode, newCoupledNode) && Objects.equals(this.resolvedNode, newResolvedNode))
        {
            return;
        }
        this.coupledNode = newCoupledNode;
        this.resolvedNode = newResolvedNode;
        this.subscriptions.rebind();
        if (!this.initializing && !this.closed)
        {
            this.onReferenceChanged.accept(this.resolvedNode);
        }
    }

    /**
     * Resolves a coupled node. Default input parameter nodes are evaluated to the network node whose id they produce.
     * @param coupledNode coupled node, may be {@code null}
     * @return resolved node, or {@code null} if there is none
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    private XsdTreeNode resolve(final XsdTreeNode coupledNode)
    {
        if (coupledNode == null || !XsdPaths.DEFAULT_INPUT_PARAMETER_STRING.equals(coupledNode.getPathString()))
        {
            return coupledNode;
        }
        String inputId = coupledNode.getId();
        if (inputId == null || inputId.length() < 2)
        {
            return null;
        }
        String nodeId;
        try
        {
            nodeId = (String) this.eval.get().evaluate(inputId.substring(1, inputId.length() - 1));
        }
        catch (RuntimeException exception)
        {
            return null;
        }
        if (nodeId == null)
        {
            return null;
        }
        for (XsdTreeNode child : this.root.getChildren())
        {
            if (child.getPathString().equals(XsdPaths.NETWORK))
            {
                for (XsdTreeNode networkElement : child.getChildren())
                {
                    if (networkElement.isType("Node") && nodeId.equals(networkElement.getId()))
                    {
                        return networkElement;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Returns the resolved node when it differs from the coupled node.
     * @return resolved node that needs a separate refresh subscription, or {@code null}
     */
    private XsdTreeNode differentResolvedNode()
    {
        return this.resolvedNode != null && !this.resolvedNode.equals(this.coupledNode) ? this.resolvedNode : null;
    }

    /**
     * Checks that this reference can still be used.
     */
    private void checkOpen()
    {
        Throw.when(this.closed, IllegalStateException.class, "CoupledNodeRef has been closed.");
    }

    @Override
    public void close()
    {
        if (this.closed)
        {
            return;
        }
        this.closed = true;
        this.subscriptions.close();
    }

}
