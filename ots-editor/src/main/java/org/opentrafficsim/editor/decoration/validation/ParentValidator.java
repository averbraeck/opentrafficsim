package org.opentrafficsim.editor.decoration.validation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.djutils.exceptions.Throw;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.decoration.AbstractNodeDecoratorRemove;
import org.opentrafficsim.editor.extensions.Adapters;

/**
 * Validates that the Parent attribute of a node does not refer to self, either directly or indirectly.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class ParentValidator extends AbstractNodeDecoratorRemove implements ValueValidator
{

    /** Ordering id. **/
    private final long orderingId = NEXT_ID.incrementAndGet();

    /** Context level within which the parents may be found. */
    private String contextPath;

    /** Attribute identifying a parent. */
    private String idAttribute;

    /** Attribute referring to a parent. */
    private String parentAttribute;

    /** All nodes created under the path. */
    private Map<XsdTreeNode, Set<XsdTreeNode>> nodes = new LinkedHashMap<>();

    /** Boolean supplier with logic on when to ignore validation. */
    private final Supplier<Boolean> ignoreValidation;

    /**
     * Constructor.
     * @param editor editor.
     * @param path path of the nodes that have a Parent attribute referring to another node under the same path.
     */
    public ParentValidator(final OtsEditor editor, final String path)
    {
        super(editor, (n) -> n.isType(path));
        this.contextPath = "Ots";
        this.idAttribute = "Id";
        this.parentAttribute = "Parent";
        this.ignoreValidation = editor::ignoreChanges;
    }

    /**
     * Sets the context path, which should refer to a higher level node relative to the nodes at the regular path. Default is
     * "Ots".
     * @param contextPath context level within which the parents may be found.
     * @return this validator for method chaining.
     */
    @SuppressWarnings("hiddenfield")
    public ParentValidator setContext(final String contextPath)
    {
        this.contextPath = contextPath;
        return this;
    }

    /**
     * Sets the attribute that is the identifying attribute of a parent. Default is "Id".
     * @param idAttribute attribute identifying a parent.
     * @return this validator for method chaining.
     */
    @SuppressWarnings("hiddenfield")
    public ParentValidator setIdAttribute(final String idAttribute)
    {
        this.idAttribute = idAttribute;
        return this;
    }

    /**
     * Sets the attribute that refers to a parent. Default is "Parent".
     * @param parentAttribute attribute referring to a parent.
     * @return this validator for method chaining.
     */
    @SuppressWarnings("hiddenfield")
    public ParentValidator setParentAttribute(final String parentAttribute)
    {
        this.parentAttribute = parentAttribute;
        return this;
    }

    @Override
    public boolean ignoreValidation()
    {
        return this.ignoreValidation.get();
    }

    @Override
    public Optional<String> validateDelegate(final XsdTreeNode node)
    {
        String value = parentValue(node);
        if (value == null || value.isEmpty() || !node.isActive())
        {
            return Optional.empty();
        }
        List<XsdTreeNode> list = new ArrayList<>();
        list.add(node);
        return Optional.ofNullable(validateParent(getContext(node), value, list));
    }

    /**
     * Finds the parent node, checks whether it is referring to an exiting node in the list, and moves to the next parent.
     * @param context context, i.e. all relevant possible parent nodes.
     * @param parentId id of next parent node to find.
     * @param nodeList list of nodes so far, every next node is the parent of the previous.
     * @return message if the parent refers to self, directly or indirectly, or {@code null} otherwise.
     */
    private String validateParent(final Set<XsdTreeNode> context, final String parentId, final List<XsdTreeNode> nodeList)
    {
        for (XsdTreeNode nodeInContext : context)
        {
            if (nodeInContext.isActive() && parentId.equals(idValue(nodeInContext)))
            {
                int index = nodeList.indexOf(nodeInContext);
                if (index == 0)
                {
                    StringBuilder str = new StringBuilder("Parent refers to self: ");
                    String separator = "";
                    for (XsdTreeNode node : nodeList)
                    {
                        str.append(separator).append(node.getAttributeValueOrDefault(this.idAttribute));
                        separator = " > ";
                    }
                    str.append(separator).append(nodeInContext.getAttributeValueOrDefault(this.idAttribute));
                    return str.toString(); // A > B > C > A ... report at A
                }
                else if (index > 0)
                {
                    return null; // A > B > C > C > C ... report at C, not at A
                }
                String value = parentValue(nodeInContext);
                if (value == null || value.isEmpty())
                {
                    return null;
                }
                nodeList.add(nodeInContext);
                return validateParent(context, value, nodeList);
            }
        }
        return null;
    }

    /**
     * Returns the interpreted value of the attribute that refers to the parent.
     * @param node node to get the parent value from.
     * @return interpreted parent value, or {@code null} if the value is missing or invalid.
     */
    private String parentValue(final XsdTreeNode node)
    {
        return Adapters.parseOrNull(node.getRoot().getEval(), node.getAttributeValueOrDefault(this.parentAttribute),
                String.class);
    }

    /**
     * Returns the interpreted value of the attribute that identifies the parent.
     * @param node node to get the parent id value from.
     * @return interpreted parent id value, or {@code null} if the value is missing or invalid.
     */
    private String idValue(final XsdTreeNode node)
    {
        if ("Id".equals(this.idAttribute))
        {
            // Id is not expression-capable
            return node.getAttributeValueOrDefault(this.idAttribute);
        }
        return Adapters.parseOrNull(node.getRoot().getEval(), node.getAttributeValueOrDefault(this.idAttribute),
                String.class);
    }

    @Override
    public void notifyCreated(final XsdTreeNode node)
    {
        node.addAttributeValidator(this.parentAttribute, this);
        getContext(node).add(node);
    }

    @Override
    public void notifyRemoved(final XsdTreeNode node)
    {
        getContext(node).remove(node);
    }

    /**
     * Returns the context of the given node, i.e. all relevant possible parent nodes.
     * @param node node.
     * @return context of the given node, i.e. all relevant possible parent nodes.
     */
    private Set<XsdTreeNode> getContext(final XsdTreeNode node)
    {
        XsdTreeNode parent = node;
        while (parent != null && !parent.getPathString().equals(this.contextPath))
        {
            parent = parent.getParent();
        }
        Throw.whenNull(parent, "parent");
        return this.nodes.computeIfAbsent(parent, (p) -> new LinkedHashSet<>());
    }

    @Override
    public long getOrderingId()
    {
        return this.orderingId;
    }

}
