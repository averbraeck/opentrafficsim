package org.opentrafficsim.editor.listeners;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventType;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.editor.EvalWrapper;
import org.opentrafficsim.editor.XsdPaths;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;

/**
 * Live reference to a node. The node is either coupled through an attribute of an owner node, or is the parent of the owner
 * node. Attribute-coupled nodes that are default input parameters are resolved to a network element of the given type whose id
 * they produce. The type is assumed to be a child type of {@link XsdPaths#NETWORK}, for example "Node", "Link" or "Centroid".
 * While the reference is unresolved, it listens to id changes of network elements of the referenced type, so a node that is
 * renamed to the referenced id is picked up. Listeners registered with {@link #listen} are automatically rebound when the
 * referenced node changes.
 * <p>
 * The initial resolution does not invoke the change callback as this class is often created during initialization of its owner.
 * This owner is expected to do a callback after initialization. The callback is invoked with {@code null} when the reference is
 * cleared, for example when the owner or referenced node is removed.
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

    /** Invoked when the resolved node changes. */
    private final Consumer<XsdTreeNode> onReferenceChanged;

    /** Owner node. */
    private final XsdTreeNode owner;

    /** Attribute of the owner that contains the reference, or {@code null} if the parent is referenced. */
    private final String attribute;

    /** Type of the referenced network element, e.g. "Node", "Link" or "Centroid". */
    private final String referencedType;

    /** Evaluator used to resolve default input parameter nodes and observe parameter changes. */
    private final EvalWrapper eval;

    /** Raw node from which the resolved node is derived. */
    private XsdTreeNode coupledNode;

    /**
     * Resolved node that is exposed by this reference. This can be different from {@link #coupledNode} as that can point to an
     * input parameter.
     */
    private XsdTreeNode resolvedNode;

    /** Whether the reference is still resolving its initial node. */
    private boolean initializing = true;

    /** Subscription to id changes of network elements of the referenced type while the reference is unresolved. */
    private Subscriptions unresolvedIdWatch;

    /** Whether this reference has been closed. */
    private boolean closed;

    /**
     * Constructor for a reference through an attribute of the owner.
     * @param owner owner node
     * @param attribute reference attribute
     * @param referencedType type of the referenced network element, e.g. "Node", "Link" or "Centroid"
     * @param eval evaluator for default input parameter expressions and parameter changes
     * @param onReferenceChanged invoked with the new node when the resolved node changes, with {@code null} when cleared
     */
    public CoupledNodeRef(final XsdTreeNode owner, final String attribute, final String referencedType, final EvalWrapper eval,
            final Consumer<XsdTreeNode> onReferenceChanged)
    {
        this(owner, attribute, referencedType, eval, onReferenceChanged, false);
    }

    /**
     * Constructor.
     * @param owner owner node
     * @param attribute reference attribute, or {@code null} if the parent is referenced
     * @param referencedType type of the referenced network element, e.g. "Node", "Link" or "Centroid"
     * @param eval evaluator for default input parameter expressions and parameter changes
     * @param onReferenceChanged invoked with the new node when the resolved node changes, with {@code null} when cleared
     * @param parentReference whether the parent of the owner is referenced
     */
    private CoupledNodeRef(final XsdTreeNode owner, final String attribute, final String referencedType, final EvalWrapper eval,
            final Consumer<XsdTreeNode> onReferenceChanged, final boolean parentReference)
    {
        Throw.whenNull(owner, "owner");
        Throw.whenNull(onReferenceChanged, "onReferenceChanged");
        if (!parentReference)
        {
            Throw.whenNull(attribute, "attribute");
            Throw.whenNull(referencedType, "referencedType");
            Throw.when(referencedType.isEmpty(), IllegalArgumentException.class, "referencedType cannot be empty.");
            Throw.whenNull(eval, "eval");
        }
        this.owner = owner;
        this.attribute = parentReference ? null : attribute;
        this.referencedType = parentReference ? null : referencedType;
        this.eval = parentReference ? null : eval;
        this.onReferenceChanged = onReferenceChanged;
        initialize();
    }

    /**
     * Creates a reference to the parent of the owner.
     * @param owner owner node
     * @param onReferenceChanged invoked with the new node when the parent changes, with {@code null} when cleared
     * @return reference to the parent of the owner
     */
    public static CoupledNodeRef forParent(final XsdTreeNode owner, final Consumer<XsdTreeNode> onReferenceChanged)
    {
        return new CoupledNodeRef(owner, null, null, null, onReferenceChanged, true);
    }

    /**
     * Registers the subscriptions for the route-dependent and common sources, and resolves the initial node.
     */
    private void initialize()
    {
        XsdTreeNodeRoot root = this.owner.getRoot();
        this.subscriptions.add(Subscriptions.removed(root, (node) -> Objects.equals(node, this.owner) || isReferencedNode(node),
                (node) -> apply(null)));
        if (this.attribute != null)
        {
            this.subscriptions.add(Subscriptions.created(root, (node) -> true, (node) -> refresh()));
            this.subscriptions.add(Subscriptions.node(this.owner, (event) ->
            {
                Object[] content = content(event);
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
        updateUnresolvedIdWatch();
        this.subscriptions.rebind();
        if (!this.initializing && !this.closed)
        {
            this.onReferenceChanged.accept(this.resolvedNode);
        }
    }

    /**
     * Resolves a coupled node to the node that is exposed by this reference. Default input parameter nodes are resolved to the
     * network element of the referenced type whose id they produce. Other nodes are forwarded.
     * @param coupledNode coupled node, may be {@code null}
     * @return resolved node, or {@code null} if there is none
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    private XsdTreeNode resolve(final XsdTreeNode coupledNode)
    {
        if (coupledNode == null || this.eval == null
                || !XsdPaths.DEFAULT_INPUT_PARAMETER_STRING.equals(coupledNode.getPathString()))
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
        for (XsdTreeNode networkElement : coupledNode.getRoot().getFirstChild("Network").getChildren())
        {
            if (networkElement.isType(this.referencedType) && nodeId.equals(networkElement.getId()))
            {
                return networkElement;
            }
        }
        return null;
    }

    /**
     * Re-resolves the reference from its source.
     */
    private void refresh()
    {
        if (this.closed)
        {
            return;
        }
        apply(this.attribute == null ? this.owner.getParent()
                : this.owner.getCoupledNodeAttribute(this.attribute).orElse(null));
    }

    /**
     * Registers or removes the subscription to id changes of network elements of the referenced type. Such a change can make an
     * unresolved reference resolve, which is not observed by a listener on the resolved node as there is none.
     */
    private void updateUnresolvedIdWatch()
    {
        boolean watch = !this.closed && this.attribute != null && this.resolvedNode == null;
        if (watch && this.unresolvedIdWatch == null)
        {
            Subscriptions idWatch = new Subscriptions();
            idWatch.add(Subscriptions.subtree(this.owner.getRoot().getFirstChild("Network"),
                    (node) -> node.isType(this.referencedType), this::idChanged, XsdTreeNode.ATTRIBUTE_CHANGED));
            this.unresolvedIdWatch = idWatch;
        }
        else if (!watch && this.unresolvedIdWatch != null)
        {
            this.unresolvedIdWatch.close();
            this.unresolvedIdWatch = null;
        }
    }

    /**
     * Refreshes the reference when the id of a network element of the referenced type changed, as this can make an unresolved
     * reference resolve.
     * @param event attribute changed event
     */
    private void idChanged(final Event event)
    {
        Object[] content = content(event);
        if (content.length > 1 && "Id".equals(content[1]))
        {
            refresh();
        }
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
     * Returns whether a removed node is currently used by this reference.
     * @param node removed node
     * @return whether the node is coupled or resolved
     */
    private boolean isReferencedNode(final XsdTreeNode node)
    {
        return Objects.equals(node, this.coupledNode) || Objects.equals(node, this.resolvedNode);
    }

    /**
     * Checks that this reference can still be used.
     */
    private void checkOpen()
    {
        Throw.when(this.closed, IllegalStateException.class, "CoupledNodeRef has been closed.");
    }

    /**
     * Returns the content of an event as an object array.
     * @param event event
     * @return event content as an object array
     */
    private static Object[] content(final Event event)
    {
        Throw.whenNull(event, "event");
        Object content = event.getContent();
        Throw.when(!(content instanceof Object[]), IllegalArgumentException.class,
                "Expected event content as an object array.");
        return (Object[]) content;
    }

    @Override
    public void close()
    {
        if (this.closed)
        {
            return;
        }
        this.closed = true;
        if (this.unresolvedIdWatch != null)
        {
            this.unresolvedIdWatch.close();
            this.unresolvedIdWatch = null;
        }
        this.subscriptions.close();
    }

}
