package org.opentrafficsim.editor.decoration.validation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.reference.ReferenceType;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.editor.XsdTreeNode;
import org.w3c.dom.Node;

/**
 * Validator for xsd:key and xsd:unique. Functionality these are very similar, with both allowing to define multiple fields.
 * They register with the right nodes in the same way. Both xsd:key or xsd:unique will check a range of values for uniqueness
 * and only differ in whether all values need to be present. This class will maintain a list of nodes (fed automatically by an
 * external listener) and validate against (set of) field(s) uniqueness over those nodes.
 * <p>
 * The KeyValidator class is prepared to work together with a KeyrefValidator, by maintaining a list of dependent
 * KeyrefValidators, and notifying them if a field value in this KeyValidator was changed.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class KeyValidator extends XPathValidator implements EventListener
{

    /** Key validators (xsd:keyref) that are using this key validator (xsd:key) to validate. */
    private Set<KeyrefValidator> listeningKeyrefValidators = new LinkedHashSet<>();

    /** Selected nodes maintained for an xsd:key or xsd:unique, grouped per context node. */
    private final Map<XsdTreeNode, Set<XsdTreeNode>> keyNodes = new LinkedHashMap<>();

    /** For each key node, this map remembers which field depends on what attribute. */
    private final Map<XsdTreeNode, Map<String, Integer>> keyNodeAttributeFieldIndices = new LinkedHashMap<>();

    /** For each key node, this map remembers which field depends on its value. */
    private final Map<XsdTreeNode, Integer> keyNodeValueFieldIndices = new LinkedHashMap<>();

    /**
     * Constructor.
     * @param keyNode node defining the xsd:key or xsd:unique
     * @param keyPath path where the key was defined, defining the context
     * @param ignore boolean supplier with logic on when to ignore validation
     */
    public KeyValidator(final Node keyNode, final String keyPath, final Supplier<Boolean> ignore)
    {
        super(keyNode, keyPath, ignore);
        Throw.when(!keyNode.getNodeName().equals("xsd:key") && !keyNode.getNodeName().equals("xsd:unique"),
                IllegalArgumentException.class, "The given node is not an xsd:key or xsd:unique node.");
    }

    /**
     * Returns whether the candidate can be set on the given attribute without creating a duplicate key. Other fields of a
     * composite key are taken from their current values.
     * @param node node on which the attribute is set
     * @param attribute attribute name
     * @param candidate parsed candidate value, may be {@code null}
     * @return whether the candidate is available
     */
    public boolean isAttributeValueAvailable(final XsdTreeNode node, final String attribute, final String candidate)
    {
        if (ignoreValidation())
        {
            return true;
        }
        Map<String, Integer> fieldIndices = this.keyNodeAttributeFieldIndices.get(node);
        Integer fieldIndex = fieldIndices == null ? null : fieldIndices.get(attribute);
        return fieldIndex == null || isAvailable(node, fieldIndex, candidate);
    }

    /**
     * Returns whether the candidate can be set as the value of the given node without creating a duplicate key. Other fields of
     * a composite key are taken from their current values.
     * @param node node on which the value is set
     * @param candidate parsed candidate value, may be {@code null}
     * @return whether the candidate is available
     */
    public boolean isValueAvailable(final XsdTreeNode node, final String candidate)
    {
        if (ignoreValidation())
        {
            return true;
        }
        Integer fieldIndex = this.keyNodeValueFieldIndices.get(node);
        return fieldIndex == null || isAvailable(node, fieldIndex, candidate);
    }

    /**
     * Returns whether a candidate for one field gives a key tuple that is not used by another node in the same context.
     * @param node node on which the field value is set
     * @param fieldIndex index of the field that is set
     * @param candidate parsed candidate value, may be {@code null}
     * @return whether the resulting key tuple is available
     */
    private boolean isAvailable(final XsdTreeNode node, final int fieldIndex, final String candidate)
    {
        String value = candidate == null || candidate.isEmpty() ? null : candidate;
        if (value == null && getKeyNode().getNodeName().equals("xsd:key"))
        {
            return false; // a required key field may not be empty
        }
        List<String> values = gatherFieldValues(node);
        if (fieldIndex < 0 || fieldIndex >= values.size())
        {
            return true;
        }
        values.set(fieldIndex, value);
        Map<XsdTreeNode, List<String>> contextValues = gatherFieldValuesInContext(node);
        contextValues.remove(getSelectorNode(node));
        return !contextValues.containsValue(values);
    }

    @Override
    public void addNode(final XsdTreeNode node)
    {
        for (int fieldIndex = 0; fieldIndex < getFields().size(); fieldIndex++)
        {
            Field field = getFields().get(fieldIndex);
            int pathIndex = field.attach(node);
            if (pathIndex >= 0)
            {
                String path = field.getFieldPath(pathIndex);
                int attr = path.indexOf("@");
                if (attr < 0)
                {
                    node.addValueValidator(this, field);
                    node.addListener(this, XsdTreeNode.VALUE_CHANGED, ReferenceType.WEAK);
                    this.keyNodeValueFieldIndices.put(node, fieldIndex);
                }
                else
                {
                    String attribute = path.substring(attr + 1);
                    node.addAttributeValidator(attribute, this, field);
                    node.addListener(this, XsdTreeNode.ATTRIBUTE_CHANGED, ReferenceType.WEAK);
                    this.keyNodeAttributeFieldIndices.computeIfAbsent(node, (n) -> new LinkedHashMap<>()).put(attribute,
                            fieldIndex);
                }
                node.addListener(this, XsdTreeNode.ACTIVATION_CHANGED, ReferenceType.WEAK);
                if (node.isChoice())
                {
                    node.addListener(this, XsdTreeNode.OPTION_CHANGED, ReferenceType.WEAK);
                }
            }
        }

        if (isSelectedInContext(node))
        {
            node.addListener(this, XsdTreeNode.ACTIVATION_CHANGED, ReferenceType.WEAK);
            this.keyNodes.computeIfAbsent(getContext(node), (key) -> new LinkedHashSet<>()).add(node);
            invalidateAllDependent(); // new node may contain value set that a keyref wants to couple to
        }
    }

    @Override
    public void removeNode(final XsdTreeNode node)
    {
        super.removeNode(node);
        removeNodeKeepListening(node);
        node.removeListener(this, XsdTreeNode.VALUE_CHANGED);
        node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
        node.removeListener(this, XsdTreeNode.ACTIVATION_CHANGED);
        node.removeListener(this, XsdTreeNode.OPTION_CHANGED);
    }

    @Override
    public Optional<String> validateDelegate(final XsdTreeNode node)
    {
        if (node.getParent() == null)
        {
            return Optional.empty(); // Node was deleted, but is still visible in the GUI tree for a moment
        }
        List<String> values = gatherFieldValues(node);
        if (values.contains(null))
        {
            if (getKeyNode().getNodeName().equals("xsd:key"))
            {
                // xsd:key; all must be present
                List<String> missing = new ArrayList<>();
                for (int i = 0; i < values.size(); i++)
                {
                    if (values.get(i) == null)
                    {
                        missing.add(userFriendlyXPath(getFields().get(i).getFullFieldName()));
                    }
                }
                if (missing.size() == 1)
                {
                    return Optional.of("Insufficient number of values, missing " + missing.get(0) + ".");
                }
                return Optional.of("Insufficient number of values, missing " + missing + ".");
            }
            else
            {
                // xsd:unique with null value so this set of values is excluded from comparison (only full sets must be unique)
                return Optional.empty();
            }
        }
        Collection<List<String>> set = gatherFieldValuesInContext(node).values();
        if (Collections.frequency(set, values) > 1)
        {
            if (getFields().size() == 1)
            {
                String name = userFriendlyXPath(getFields().get(0).getFullFieldName());
                return Optional.of("Value " + values.get(0) + " for " + name + " is not unique within "
                        + userFriendlyXPath(getKeyPath()) + ".");
            }
            return Optional.of("Values " + values + " are not unique within " + userFriendlyXPath(getKeyPath()) + ".");
        }
        return Optional.empty();
    }

    @Override
    public void notify(final Event event)
    {
        // add/remove on activation/selection, and invalidate all dependent keyrefs
        if (XsdTreeNode.ACTIVATION_CHANGED.equals(event.getType()))
        {
            Object[] content = (Object[]) event.getContent();
            XsdTreeNode node = (XsdTreeNode) content[0];
            boolean active = (boolean) content[1];
            invalidateAllInContext(node);
            activationOrChoiceStatusChanged(node, active);
            invalidateAllDependent();
        }
        else if (XsdTreeNode.VALUE_CHANGED.equals(event.getType()))
        {
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            invalidateAllInContext(node);
            Integer fieldIndex = this.keyNodeValueFieldIndices.get(node);
            if (fieldIndex != null)
            {
                updateReferringKeyrefs(node, fieldIndex, node.getValueOrDefault());
            }
            invalidateAllDependent();
        }
        else if (XsdTreeNode.ATTRIBUTE_CHANGED.equals(event.getType()))
        {
            Object[] content = (Object[]) event.getContent();
            XsdTreeNode node = (XsdTreeNode) content[0];
            if (!this.keyNodeAttributeFieldIndices.containsKey(node))
            {
                return;
            }
            String attribute = (String) content[1];
            Map<String, Integer> attributeFields = this.keyNodeAttributeFieldIndices.get(node);
            if (!attributeFields.containsKey(attribute))
            {
                return;
            }
            invalidateAllInContext(node);
            updateReferringKeyrefs(node, attributeFields.get(attribute), node.getAttributeValueOrDefault(attribute));
            invalidateAllDependent();
        }
        else if (XsdTreeNode.OPTION_CHANGED.equals(event.getType()))
        {
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            invalidateAllInContext(node);
            activationOrChoiceStatusChanged(node, node.equals(node.getOption()));
            invalidateAllDependent();
        }
    }

    /**
     * Recursively removes or adds the children from an activated or deactivated node to/from this key. Children of a
     * deactivated node no longer have valid key values. Only active nodes are considered.
     * @param node node to remove or add
     * @param activeOrSelected when node was activated or selected, child nodes are added, otherwise removed
     */
    private void activationOrChoiceStatusChanged(final XsdTreeNode node, final boolean activeOrSelected)
    {
        if (activeOrSelected)
        {
            if (!this.keyNodeValueFieldIndices.containsKey(node) && !this.keyNodeAttributeFieldIndices.containsKey(node))
            {
                addNode(node);
            }
            else
            {
                // skip overwriting the listeners, but we do need to update validity
                getFields().forEach((f) -> f.attach(node));
                invalidateAllDependent();
            }
        }
        else
        {
            removeNodeKeepListening(node);
        }
        if (node.isActive())
        {
            node.getChildren().forEach((c) -> activationOrChoiceStatusChanged(c, activeOrSelected));
        }
    }

    /**
     * Remove node. This method is called internally for children of deactivated or unselected nodes, in which case we do not
     * want to remove this validator as listener on the node, for when it gets activated or selected later.
     * @param node node to remove
     */
    private void removeNodeKeepListening(final XsdTreeNode node)
    {
        this.listeningKeyrefValidators.forEach((keyref) -> keyref.removeNode(node)); // no longer coupled to keyref
        for (Set<XsdTreeNode> set : this.keyNodes.values())
        {
            if (set.contains(node))
            {
                set.remove(node);
                invalidateAllDependent();
                set.forEach((n) -> n.invalidate());
            }
        }
        if (!this.listeningKeyrefValidators.isEmpty())
        {
            node.removeListener(this, XsdTreeNode.VALUE_CHANGED);
            node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
        }
        super.removeNode(node); // removes this node from attached fields
        this.keyNodeValueFieldIndices.remove(node);
        this.keyNodeAttributeFieldIndices.remove(node);
    }

    /**
     * Update value in nodes that refer with xsd:keyref to a value that was changed. A value only reaches the model when it is
     * valid, or when it is explicitly committed, so coupled keyrefs follow the actual value in both cases.
     * @param node node on which the value was changed
     * @param fieldIndex index of field that was changed
     * @param newValue new value
     */
    private void updateReferringKeyrefs(final XsdTreeNode node, final int fieldIndex, final String newValue)
    {
        if (ignoreValidation() || fieldIndex < 0)
        {
            return; // bulk changes and uncoupled fields do not update keyrefs
        }
        for (KeyrefValidator validator : this.listeningKeyrefValidators)
        {
            validator.updateFieldValue(node, fieldIndex, newValue);
        }
    }

    /**
     * Returns the present values of the fields for each node within the given context. Value sets containing {@code null} are
     * not returned, as these are invalid for xsd:key's, and ignored for xsd:unique's.
     * @param nodeInContext node that is in the right context
     * @return list of all values per key node
     */
    Map<XsdTreeNode, List<String>> gatherFieldValuesInContext(final XsdTreeNode nodeInContext)
    {
        XsdTreeNode context = getContext(nodeInContext);
        Map<XsdTreeNode, List<String>> map = new LinkedHashMap<>();
        for (XsdTreeNode keyNode : this.keyNodes.computeIfAbsent(context, (key) -> new LinkedHashSet<>()))
        {
            if (keyNode.isActive())
            {
                List<String> values = gatherFieldValues(keyNode);
                // only sets without null (xsd:key must have all values, xsd:unique ignores those sets)
                if (!values.contains(null))
                {
                    map.put(keyNode, values);
                }
            }
        }
        return map;
    }

    /**
     * Invalidate all nodes within the same context.
     * @param node node within context
     */
    private void invalidateAllInContext(final XsdTreeNode node)
    {
        if (ignoreValidation())
        {
            return;
        }
        Set<XsdTreeNode> set = this.keyNodes.get(getContext(node));
        if (set != null)
        {
            set.forEach((n) -> n.invalidate());
        }
    }

    /**
     * Invalidates all nodes that depend on this key, as a key node was added or changed.
     */
    private void invalidateAllDependent()
    {
        if (ignoreValidation())
        {
            return;
        }
        this.listeningKeyrefValidators.forEach((validator) -> validator.invalidateKeyrefNodes());
    }

    /**
     * Shifts couplings that refer to this key to a new key value. The request is forwarded to all keyref validators that listen
     * to this key; each determines which of its referring nodes are related to the moved child sub-tree.
     * @param movedChild child that was moved from the coupled node to a different similar node
     * @param newValue new key value pointing to the different similar node
     */
    public void shiftCoupling(final XsdTreeNode movedChild, final String newValue)
    {
        this.listeningKeyrefValidators.forEach((validator) -> validator.shiftCoupling(movedChild, newValue));
    }

    /**
     * Adds a keyref validator as listening to this key.
     * @param keyrefValidator keyref validator
     */
    void addListeningKeyrefValidator(final KeyrefValidator keyrefValidator)
    {
        this.listeningKeyrefValidators.add(keyrefValidator);
    }

}
