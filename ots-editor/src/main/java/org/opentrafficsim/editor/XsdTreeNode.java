package org.opentrafficsim.editor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.xml.parsers.ParserConfigurationException;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventListenerMap;
import org.djutils.event.EventType;
import org.djutils.event.LocalEventProducer;
import org.djutils.event.reference.Reference;
import org.djutils.event.reference.ReferenceType;
import org.djutils.exceptions.Throw;
import org.djutils.immutablecollections.ImmutableArrayList;
import org.djutils.immutablecollections.ImmutableList;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.base.logger.Logger;
import org.opentrafficsim.editor.DocumentReader.DocumentResource;
import org.opentrafficsim.editor.DocumentReader.NodeAnnotation;
import org.opentrafficsim.editor.XsdTreeNodeUtil.LoadingIndices;
import org.opentrafficsim.editor.XsdTreeNodeUtil.Occurs;
import org.opentrafficsim.editor.decoration.validation.CoupledValidator;
import org.opentrafficsim.editor.decoration.validation.KeyValidator;
import org.opentrafficsim.editor.decoration.validation.KeyrefValidator;
import org.opentrafficsim.editor.decoration.validation.ValueValidator;
import org.opentrafficsim.editor.decoration.validation.ValueValidator.Whitespace;
import org.opentrafficsim.editor.extensions.Adapters;
import org.opentrafficsim.road.network.factory.xml.AdapterRegistry;
import org.opentrafficsim.swing.gui.OtsSimulationPanel;
import org.opentrafficsim.xml.bindings.ExpressionAdapter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Underlying data structure object of the editor. Starting with the root node "Ots", all the information is stored in a tree.
 * The tree follows the XSD logic, e.g. "Ots.Network.Link". {@code XsdTreeNode}'s have a {@code Node} object from the XSD DOM
 * tree. From this information it can be derived what the child nodes should be, and which attributes are contained.<br>
 * <br>
 * This class is mostly straightforward in the sense that there are direct parent-child relations, and that changing an option
 * replaces a node. When an xsd:sequence is part of an xsd:choice or xsd:all, things become complex as the xsd:sequence is a
 * single option. Therefore the xsd:sequence becomes a node visible in the tree, when it's an option under a choice.
 * Furthermore, for each xsd:choice or xsd:all node an {@code XsdTreeNode} is created that is not visible in the tree. It stores
 * all options {@code XsdTreeNode}'s and knows what option is selected. Only one option is ever in the list of children of the
 * parent node.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class XsdTreeNode extends LocalEventProducer
{

    /** Event when a node value is changed. */
    public static final EventType VALUE_CHANGED = new EventType("VALUECHANGED",
            new MetaData("Value changed", "Value changed on node",
                    new ObjectDescriptor("Node", "Node with changed value", XsdTreeNode.class),
                    new ObjectDescriptor("Previous", "Previous node value", String.class)));

    /** Event when an attribute value is changed. */
    public static final EventType ATTRIBUTE_CHANGED = new EventType("ATTRIBUTECHANGED",
            new MetaData("Attribute changed", "Attribute changed on node",
                    new ObjectDescriptor("Node", "Node with changed attribute value", XsdTreeNode.class),
                    new ObjectDescriptor("Attribute", "Name of the attribute", String.class),
                    new ObjectDescriptor("Previous", "Previous attribute value", String.class)));

    /** Event when an option is changed. */
    public static final EventType OPTION_CHANGED = new EventType("OPTIONCHANGED",
            new MetaData("Option changed", "Option changed on node",
                    new ObjectDescriptor("Node", "Node on which the event is called", XsdTreeNode.class),
                    new ObjectDescriptor("Selected", "Newly selected option node", XsdTreeNode.class),
                    new ObjectDescriptor("Previous", "Previously selected option node", XsdTreeNode.class)));

    /** Event when an option is changed. */
    public static final EventType ACTIVATION_CHANGED = new EventType("ACTIVATIONCHANGED",
            new MetaData("Activation changed", "Activation changed on node",
                    new ObjectDescriptor("Node", "Node with changed activation.", XsdTreeNode.class),
                    new ObjectDescriptor("Activation", "New activation state.", Boolean.class)));

    /** Event when a node is moved. */
    public static final EventType MOVED = new EventType("MOVED",
            new MetaData("Node moved", "Node moved", new ObjectDescriptor("Node", "Node that was moved.", XsdTreeNode.class),
                    new ObjectDescriptor("OldIndex", "Old index.", Integer.class),
                    new ObjectDescriptor("NewIndex", "New index.", Integer.class)));

    /** Limit on displayed option name to avoid huge menu's. */
    private static final int MAX_OPTIONNAME_LENGTH = 64;

    /** Parent node. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    XsdTreeNode parent;

    /** Whether the node is expanded. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    boolean expanded;

    /** Node from XSD that this {@code XsdTreeNode} represents. Most typically an xsd:element node. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    Node xsdNode;

    /** Nodes from XSD that are between the XSD node of the parent, and this tree node's XSD node. */
    private final ImmutableList<Node> hiddenNodes;

    /**
     * Element defining node that referred to a type. The type is defined by {@link #xsdNode}, the referring node is used for
     * original information on name and occurrence. For simple element nodes this is {@code null}.
     */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    Node referringXsdNode;

    /** XSD schema from which to get type and element nodes that are referred to. */
    private final Schema schema;

    /** Minimum number of this element under the parent node, as defined in minOccurs in XSD. */
    private int minOccurs = 0;

    /** Maximum number of this element under the parent node, as defined in maxOccurs in XSD. */
    private int maxOccurs = -1;

    /**
     * Path string of this element, e.g. "Ots.Definitions.RoadLayouts". This is used to identify each unique type of element.
     */
    private final String pathString;

    // ====== Choice/Options ======

    /** Choice node, represents an xsd:choice of which 1 option is shown. All options are {@code XsdTreeNode}'s themselves. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    XsdTreeNode choice;

    /** Option nodes. These can be directly applicable in the tree, or they can represent an xsd:sequence. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    List<XsdTreeNode> options;

    /** Currently selected option in the choice node. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    XsdTreeNode selected;

    // ====== Children ======

    /** Children nodes. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    List<XsdTreeNode> children;

    /** True while Undo replays recorded changes; children are then restored from the recording, not generated. */
    private static boolean replaying = false;

    /** Nodes that got an empty placeholder list during replay, completed once the replay has finished. */
    private static final List<XsdTreeNode> PLACEHOLDERS = new ArrayList<>();

    /** Whether children is an empty placeholder created during replay. */
    private boolean placeholderChildren = false;

    // ====== Attributes ======

    /** Attribute XSD nodes. */
    private List<Node> attributeNodes;

    /** Whitespace per attribute (i.e. how to handle trailing space, double spaces, etc.). */
    // mostly there will be no whitespaces, so we use null instead of an empty map
    private Map<Integer, Whitespace> attributeWhiteSpaces;

    /** Attribute values. */
    private List<String> attributeValues;

    // ====== Properties to expose to the GUI ======

    /** Whether the node is active. Inactive nodes show the user what type of node can be created in its place. */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    boolean active;

    /**
     * When the node has been deactivated, activation should only set {@code active = true}. Other parts of the activation
     * should be ignored as the node was in an active state before, i.e. those parts are in tact. Deactivation does not affect
     * those parts.
     */
    private boolean deactivated;

    /** Whether this node is identifiable, i.e. has an Id attribute. */
    private Boolean isIdentifiable;

    /** Attribute index of Id. */
    private int idIndex;

    /** Whether this node is editable, i.e. has a simple value, e.g. &lt;Node&gt;Simple value&lt;/Node&gt;. */
    private Boolean isEditable;

    /** Stored simple value of the node. */
    private String value;

    /** Value whitespace (i.e. how to handle trailing space, double spaces, etc.). */
    private Whitespace whiteSpace;

    /**
     * Whether this node is loaded from an include file, and hence should not be editable at all. (Not whether this is the
     * Include node itself).
     */
    private boolean isIncluded;

    /**
     * Whether this node is dormant. A dormant node is an option of a choice in an include file that is not selected (yet), or a
     * descendant of such a node. Included nodes cannot be edited, so an option that is not selected after loading will never
     * become selected. Listeners are therefore not informed of dormant nodes; see {@link #fireEvent(Event)}. A dormant option
     * is announced to the listeners at the moment it is selected, see {@link #setOption(XsdTreeNode)}. Dormant nodes do exist
     * in the tree structure, as loading needs them to determine which option should receive an XML element.
     */
    @SuppressWarnings("checkstyle:visibilitymodifier")
    boolean dormant;

    // ====== Interaction with visualization ======

    /** This function can be set externally and supplies an additional {@code String} to clarify this node in the tree. */
    private Function<XsdTreeNode, String> stringFunction;

    /** A consumer can be set externally and will receive this node when its pop menu item is selected. */
    private Map<String, Consumer<XsdTreeNode>> consumers = new LinkedHashMap<>();

    /** The description, may be {@code null}. */
    private String description;

    /** Cached short string for nodes where it can not change. */
    private String shortStringCache;

    /** Validators for the node itself, e.g. a check on not being a duplicate node within the parent. */
    private Set<Function<XsdTreeNode, String>> nodeValidators = new LinkedHashSet<>();

    /** Validators for the value, CoupledValidators sorted first to couple, after which other validators may invalidate. */
    private NavigableMap<ValueValidator, Object> valueValidators = new TreeMap<>();

    /** Validators for each attribute, CoupledValidators sorted first to couple, after which other validators may invalidate. */
    private Map<String, SortedSet<ValueValidator>> attributeValidators = new LinkedHashMap<>();

    /**
     * Field objects for each value validator and the attribute it validates. These field objects help the validator find the
     * correct node value, attribute value or child value from a node. Note that names alone are insufficient as names can be
     * shared between these.
     */
    private Map<String, Map<ValueValidator, Object>> attributeValidatorFields = new LinkedHashMap<>();

    /** Stored valid status, excluding children. {@code null} means unknown and that it needs to be derived. */
    private Boolean isSelfValid = null;

    /** Stored valid status, including children. {@code null} means unknown and that it needs to be derived. */
    private Boolean isValid = null;

    /** Stored value valid status. {@code null} means unknown and that it needs to be derived. */
    private Boolean valueValid = null;

    /** Value invalid message. */
    private String valueInvalidMessage = null;

    /** Stored node valid status. {@code null} means unknown and that it needs to be derived. */
    private Boolean nodeValid = null;

    /** Node invalid message (applies only to node itself, e.g. no duplicate nodes in parent). */
    private String nodeInvalidMessage = null;

    /** Stored attribute valid status. {@code null} means unknown and that it needs to be derived. */
    private List<Boolean> attributeValid;

    /** Attribute invalid message. */
    private List<String> attributeInvalidMessage;

    /**
     * Constructor for root node, based on an {@code XsdSchema}. Note: {@code XsdTreeNodeRoot} should be used for the root. The
     * {@code XsdSchema} will be available to all nodes in the tree.
     * @param schema XSD schema.
     */
    protected XsdTreeNode(final Schema schema)
    {
        Throw.whenNull(schema, "XsdSchema may not be null.");
        this.parent = null;
        this.hiddenNodes = new ImmutableArrayList<>(Collections.emptyList());
        this.schema = schema;
        this.xsdNode = this.schema.getRoot();
        this.referringXsdNode = null;
        setOccurs();
        this.pathString = buildPathLocation();
        this.active = true;
        this.isIncluded = false;
    }

    /**
     * Construct a node without referring node.
     * @param parent parent.
     * @param xsdNode XSD node that this tree node represents.
     * @param hiddenNodes nodes between the XSD node of the parent, and this tree node's XSD node.
     */
    XsdTreeNode(final XsdTreeNode parent, final Node xsdNode, final ImmutableList<Node> hiddenNodes)
    {
        this(parent, xsdNode, hiddenNodes, null);
    }

    /**
     * Constructor with referring node for extended types. If the node is xsd:choice or xsd:all, this node will represent the
     * choice. If the node is xsd:sequence, this node will represent the sequence.<br>
     * <br>
     * The hidden nodes are all elements between the parent element and this element. For example {xsd:complexType, xsd:choice}
     * between the following child element and its containing object:
     *
     * <pre>
     * &lt;xsd:element name="OBJECT"&gt;
     *   &lt;xsd:complexType&gt;
     *     &lt;xsd:choice&gt;
     *       &lt;xsd:element name="CHILD" /&gt;
     *     &lt;/xsd:choice&gt;
     *   &lt;/xsd:complexType&gt;
     * &lt;/xsd:element&gt;
     * </pre>
     *
     * The hidden nodes will not include a referring node. For example the following "OBJECT" element will result in hidden
     * nodes {xsd:complexType, xsd:sequence} and the referring node is the {@code Node} with the ref="OBJECT" attribute. The
     * {@code XsdTreeNode} representing this element will itself wrap the referred node with name="OBJECT" as shown above.
     *
     * <pre>
     * &lt;xsd:element name="PARENT"&gt;
     *   &lt;xsd:complexType&gt;
     *     &lt;xsd:sequence&gt;
     *       &lt;xsd:element ref="OBJECT" /&gt;
     *     &lt;/xsd:sequence&gt;
     *   &lt;/xsd:complexType&gt;
     * &lt;/xsd:element&gt;
     * </pre>
     *
     * @param parent parent.
     * @param xsdNode XSD node that this tree node represents.
     * @param hiddenNodes nodes between the XSD node of the parent and this tree node's XSD node.
     * @param referringXsdNode original node that referred to {@code Node} through a ref={ref} or type={type} attribute, it is
     *            used for naming and occurrence, may be {@code null} if not applicable.
     */
    XsdTreeNode(final XsdTreeNode parent, final Node xsdNode, final ImmutableList<Node> hiddenNodes,
            final Node referringXsdNode)
    {
        Throw.whenNull(xsdNode, "Node may not be null.");
        this.parent = parent;
        this.xsdNode = xsdNode;
        this.hiddenNodes = hiddenNodes;
        this.referringXsdNode = referringXsdNode;
        this.schema = parent.schema;
        setOccurs();
        this.active = this.minOccurs > 0;
        this.pathString = buildPathLocation();
        this.isIncluded = parent.isIncluded;
        this.dormant = parent.dormant;
        Node valueDefiningNode = XsdTreeNodeUtil.getValueDefiningNode(getRelevantNode(), this.schema);
        if (valueDefiningNode != null)
        {
            this.whiteSpace = ValueValidator.getWhiteSpace(valueDefiningNode, this.schema);
        }
    }

    /**
     * Sets the minOccurs and maxOccurs values based on the relevant XSD node and hidden nodes. Note that this does not comply
     * to the full XSD logic. Here, the product of minOccurs and maxOccurs is derived. For OBJECT as below this results in
     * minOccurs = 1x4 = 4 and maxOccurs = 2x5 = 10. The complete logic is that any specific combination is allowed, i.e 1x4,
     * 1x5, 2x4, 2x5 and {1x4 + 1x5}, i.e. 4, 5, 8, 9 and 10. We ignore this, as things can become highly complex when multiple
     * choices and sequences are sequenced in a parent choice or sequence.
     *
     * <pre>
     * &lt;xsd:sequence minOccurs="1" maxOccurs="2"&gt;
     *   &lt;xsd:sequence minOccurs="4" maxOccurs="5"&gt;
     *     &lt;xsd:element name="OBJECT"&gt;
     *   &lt;/xsd:sequence&gt;
     * &lt;/xsd:sequence&gt;
     * </pre>
     */
    private void setOccurs()
    {
        Node node = this.choice != null ? this.choice.xsdNode : getRelevantNode();
        this.minOccurs = Occurs.MIN.get(node);
        this.maxOccurs = Occurs.MAX.get(node);
        // An xsd:all may occur as often as the number of child elements. Presented as a choice, each element may appear once,
        // or not at all (we assume maxOccurs=1 on the child elements). Uniqueness is automatically checked elsewhere through
        // XsdAllValidator. For example we could have 1 up to N lane change incentives, all unique, but never more than N.
        if (getNodeName().equals("xsd:all"))
        {
            int childCount = 0;
            for (int i = 0; i < this.xsdNode.getChildNodes().getLength(); i++)
            {
                Node child = this.xsdNode.getChildNodes().item(i);
                if (!child.getNodeName().equals("#text"))
                {
                    childCount++;
                }
            }
            this.maxOccurs *= childCount;
        }
    }

    /**
     * Builds the path location, e.g. "Ots.Definitions.RoadLayouts".
     * @return the path location.
     */
    private String buildPathLocation()
    {
        List<XsdTreeNode> path = getPath();
        StringBuilder pathStr = new StringBuilder(((XsdTreeNode) path.get(0)).getNodeName());
        for (int i = 1; i < path.size(); i++)
        {
            String nodeString = ((XsdTreeNode) path.get(i)).getNodeName();
            // skip these intermediate node types in the path string of the sub-tree, only include if leaf path is requested
            if ((!nodeString.equals("xsd:choice") && !nodeString.equals("xsd:all") && !nodeString.equals("xsd:sequence")
                    && !nodeString.equals("xi:include")) || i == path.size() - 1)
            {
                pathStr.append(".").append(nodeString);
            }
        }
        return pathStr.toString();
    }

    /**
     * Returns the path from root to this node.
     * @return list of node along the path.
     */
    public List<XsdTreeNode> getPath()
    {
        LinkedList<XsdTreeNode> deque = new LinkedList<>();
        for (XsdTreeNode node = this; node != null; node = node.parent)
        {
            deque.addFirst(node);
        }
        return deque;
    }

    /**
     * Returns the root node.
     * @return root node.
     */
    public XsdTreeNodeRoot getRoot()
    {
        return this.parent.getRoot();
    }

    /**
     * Fires the event on this node, and additionally on the root of the tree for its all-event listeners. This allows a single
     * listener on the root to observe all changes in the data structure, rather than having to register a listener on every
     * individual node. Note that the root does not forward its own events, as it has no parent. Events about a dormant node are
     * not fired, as listeners have not been informed about the existence of that node.
     * @param event event to fire.
     */
    @Override
    public void fireEvent(final Event event)
    {
        if (isAboutDormantNode(event))
        {
            return;
        }
        super.fireEvent(event);
        getRoot().notifyAllNodesListeners(event);
    }

    /**
     * Returns whether the event is about a dormant node. All events of the tree carry the node they are about as first element
     * of their content.
     * @param event event.
     * @return whether the event is about a dormant node.
     */
    private static boolean isAboutDormantNode(final Event event)
    {
        Object content = event.getContent();
        if (content instanceof Object[])
        {
            Object[] array = (Object[]) content;
            return array.length > 0 && array[0] instanceof XsdTreeNode && ((XsdTreeNode) array[0]).dormant;
        }
        return false;
    }

    /**
     * Returns the relevant node describing this element. This is {@code this.referringXsdNode} if there is one,
     * {@code this.xsdNode} otherwise.
     * @return the relevant node describing this element
     */
    private Node getRelevantNode()
    {
        return this.referringXsdNode == null ? this.xsdNode : this.referringXsdNode;
    }

    /**
     * Returns whether this is a virtual layer node representing a sequence.
     * @return whether this is a virtual layer node representing a sequence
     */
    public boolean isSequence()
    {
        return this.xsdNode.getNodeName().equals("xsd:sequence");
    }

    // ====== Choice/Options ======

    /**
     * Returns whether this node is (part of) a choice, i.e. should show an option can be set here.
     * @return whether this node is (part of) a choice, i.e. should show an option can be set here.
     */
    public boolean isChoice()
    {
        return this.choice != null;
    }

    /**
     * Returns a list of options including current selection status.
     * @return list of options including current selection status.
     */
    public List<XsdOption> getOptions()
    {
        List<XsdOption> out = new ArrayList<>();
        if (this.choice != null)
        {
            for (XsdTreeNode node : this.choice.options)
            {
                out.add(new XsdOption(node, this.choice, node.equals(this.choice.selected)));
            }
        }
        return out;
    }

    /**
     * Sets the node as newly selected option. All current nodes from the choice set are removed from the parent node.
     * @param node newly selected node. Must be part of the choice that this node represents.
     */
    public void setOption(final XsdTreeNode node)
    {
        Throw.when(!isChoice(), IllegalStateException.class, "Setting option on node that is not (part of) a choice.");
        Throw.when(!this.choice.options.contains(node) && !this.choice.equals(node), IllegalStateException.class,
                "Setting option on node that does not have this option.");
        XsdTreeNode previous = this.choice.selected == null ? this.choice : this.choice.selected;
        if (node.equals(previous))
        {
            return;
        }
        this.choice.selected = node;
        int index = removeOptionFromParent();
        this.parent.children.add(index, node);
        node.invalidate();
        if (node.dormant && !this.choice.dormant)
        {
            // selected option that was dormant, listeners do not know it yet (if the choice is dormant, it is announced later)
            node.announce();
        }
        this.choice.options.forEach((n) -> n.fireEvent(XsdTreeNodeRoot.OPTION_CHANGED, new Object[] {n, node, previous}));
    }

    /**
     * Announces this node, which was dormant, to the listeners. If this node is an option of a choice node that was dormant,
     * the choice node is announced first. Next, all dormant nodes in the tree structure below this node are announced. Options
     * that are not selected are not part of the tree structure, and remain dormant.
     */
    private void announce()
    {
        XsdTreeNodeRoot root = getRoot();
        // if (this.choice != null && !this.choice.equals(this) && this.choice.dormant)
        // {
        // this.choice.dormant = false;
        // root.fireEvent(XsdTreeNodeRoot.NODE_CREATED, new Object[] {this.choice, this.choice.parent, -1});
        // }
        this.dormant = false;
        root.fireEvent(XsdTreeNodeRoot.NODE_CREATED, new Object[] {this, this.parent, this.parent.children.indexOf(this)});
        if (this.children != null)
        {
            for (XsdTreeNode child : new ArrayList<>(this.children))
            {
                if (child.dormant)
                {
                    child.announce();
                }
            }
        }
    }

    /**
     * Removes option from the parent and returns the appropriate index to insert newly chosen option.
     * @return insertion index for new option.
     */
    private int removeOptionFromParent()
    {
        if (this.parent.children == null)
        {
            this.parent.children = new ArrayList<>();
        }
        int removeIndex = this.parent.children.indexOf(this);
        if (removeIndex >= 0)
        {
            this.parent.children.remove(removeIndex);
            return removeIndex;
        }
        for (XsdTreeNode node : this.choice.options)
        {
            removeIndex = this.parent.children.indexOf(node);
            if (removeIndex >= 0)
            {
                this.parent.children.remove(removeIndex);
                return removeIndex;
            }
        }
        return this.parent.children.size();
    }

    /**
     * Returns the selected option.
     * @return selected option.
     */
    public XsdTreeNode getOption()
    {
        return this.choice.selected;
    }

    /**
     * Creates the option nodes as part of an xsd:choice or xsd:all node.
     */
    void createOptions()
    {
        Throw.when(!this.xsdNode.getNodeName().equals("xsd:choice") && !this.xsdNode.getNodeName().equals("xsd:all"),
                IllegalStateException.class, "Can only add options for a node of type xsd:choice or xsd:all.");
        this.options = new ArrayList<>();
        this.choice = this;
        // options in an include are dormant until selected, they can never be selected later as included nodes are read-only
        XsdTreeNodeUtil.addChildren(this.xsdNode, this.parent, this.options, this.hiddenNodes, this.schema, false,
                this.isIncluded);
        for (XsdTreeNode option : this.options)
        {
            option.minOccurs = this.minOccurs;
            option.maxOccurs = this.maxOccurs;
            if (this.minOccurs == 0)
            {
                option.active = false;
            }
            option.choice = this;
        }
        if (this.choice.xsdNode.getNodeName().equals("xsd:all"))
        {
            for (XsdTreeNode option : this.options)
            {
                XsdTreeNodeUtil.addXsdAllValidator(this.choice, option);
            }
        }
    }

    /**
     * Returns whether this node only contains a single choice and nothing else. This can be used to shortcut information shown
     * to a user, e.g. showing the selected child option in the presented name of this node.
     * @return whether this node only contains a single choice and nothing else
     */
    public boolean isSingleChoiceType()
    {
        boolean choiceFound = false;
        for (int i = 0; i < this.xsdNode.getChildNodes().getLength(); i++)
        {
            Node child = this.xsdNode.getChildNodes().item(i);
            String name = child.getNodeName();
            if (name.equals("xsd:choice") && Occurs.MAX.get(child) == 1)
            {
                if (choiceFound)
                {
                    return false;
                }
                choiceFound = true;
            }
            else if (!name.equals("#text"))
            {
                return false;
            }
        }
        return choiceFound;
    }

    // ====== Children ======

    /**
     * Returns the number of children.
     * @return number of children.
     */
    public int getChildCount()
    {
        if (!this.active)
        {
            return 0;
        }
        assureChildren();
        return this.children.size();
    }

    /**
     * Sets the given node as child of this node.
     * @param index index to insert the node.
     * @param child child node.
     */
    void setChild(final int index, final XsdTreeNode child)
    {
        if (this.children == null)
        {
            this.children = new ArrayList<>();
        }
        if (index >= this.children.size())
        {
            this.children.add(child);
        }
        else
        {
            this.children.add(index, child);
        }
        child.parent = this;
        child.invalidate();
    }

    /**
     * Returns the child at given index.
     * @param index child index.
     * @return child.
     */
    public XsdTreeNode getChild(final int index)
    {
        assureChildren();
        return this.children.get(index);
    }

    /**
     * Returns whether this node has a child with given name.
     * @param name child name
     * @return whether this node has a child with given name
     */
    public boolean hasChild(final String name)
    {
        assureChildren();
        for (XsdTreeNode child : this.children)
        {
            if (child.getNodeName().equals("xsd:sequence") || child.getNodeName().equals("xsd:choice")
                    || child.getNodeName().equals("xsd:all"))
            {
                return child.hasChild(name);
            }
            if (child.getNodeName().equals(name))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the first child with given name. The node may be within a series of xsd:sequence and xsd:choice/xsd:all
     * intermediate nodes.
     * @param name child name.
     * @return child.
     * @throws NoSuchElementException when no child with given name exists
     */
    public XsdTreeNode getFirstChild(final String name)
    {
        assureChildren();
        for (XsdTreeNode child : this.children)
        {
            if (child.getNodeName().equals("xsd:sequence") || child.getNodeName().equals("xsd:choice")
                    || child.getNodeName().equals("xsd:all"))
            {
                try
                {
                    return child.getFirstChild(name);
                }
                catch (NoSuchElementException ex)
                {
                    // continue search at other children
                }
            }
            if (child.getNodeName().equals(name))
            {
                return child;
            }
        }
        throw new NoSuchElementException("Node does not have a child named " + name);
    }

    /**
     * Returns a list of the child nodes.
     * @return list of the child nodes; safe copy.
     */
    public List<XsdTreeNode> getChildren()
    {
        assureChildren();
        return new ArrayList<>(this.children);
    }

    /**
     * Assures children are present. If a child has minOccurs &gt; 1, additional child nodes are added. Result is cached. An
     * include file is loaded without a modal dialog, as this method may be invoked from anywhere, including while painting.
     */
    protected void assureChildren()
    {
        assureChildren(false);
    }

    /**
     * Assures children are present. If a child has minOccurs &gt; 1, additional child nodes are added. Result is cached.
     * @param allowModal whether an include file may be loaded behind a modal dialog; only allow this from user actions, never
     *            from getters
     */
    private void assureChildren(final boolean allowModal)
    {
        if (this.children != null)
        {
            if (!this.placeholderChildren || replaying)
            {
                return;
            }
            this.placeholderChildren = false;
            if (!this.children.isEmpty())
            {
                return; // restored by the replay
            }
            this.children = null; // nothing was restored; generate as usual
        }
        if (!this.active)
        {
            return;
        }
        if (replaying)
        {
            this.children = new ArrayList<>();
            this.placeholderChildren = true;
            PLACEHOLDERS.add(this);
            return;
        }
        this.placeholderChildren = false;
        this.children = new ArrayList<>();
        if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
        {
            if (this.attributeValues == null || this.attributeValues.get(0) == null)
            {
                return;
            }
            DocumentResource documentResource =
                    XsdTreeNodeUtil.getDocumentInclude(getRoot().getBaseUri(), this.attributeValues.get(0));
            if (documentResource == null)
            {
                documentResource = XsdTreeNodeUtil.getDocumentInclude(getRoot().getBaseUri(), this.attributeValues.get(1));
            }
            if (documentResource != null)
            {
                XsdTreeNodeRoot root = getRoot();
                final DocumentResource resource = documentResource;
                boolean[] handled = new boolean[1];
                Runnable load = () -> handled[0] = loadInclude(resource);
                if (allowModal)
                {
                    root.getWorker().runModalBulk(load, true);
                }
                else
                {
                    root.getWorker().runBulk(load);
                }
                if (handled[0])
                {
                    return;
                }
            }
        }
        else if (!this.xsdNode.hasChildNodes())
        {
            return;
        }
        Map<Node, ImmutableList<Node>> relevantNodes = XsdTreeNodeUtil.getRelevantNodesWithChildren(this.xsdNode,
                new ImmutableArrayList<>(Collections.emptyList()), this.schema);
        for (Entry<Node, ImmutableList<Node>> entry : relevantNodes.entrySet())
        {
            XsdTreeNodeUtil.addChildren(entry.getKey(), this, this.children, entry.getValue(), this.schema, true);
        }
        for (int index = 0; index < this.children.size(); index++)
        {
            XsdTreeNode child = this.children.get(index);
            for (int occurs = 1; occurs < child.minOccurs; occurs++)
            {
                if (!child.isActive())
                {
                    child.setActive();
                }
                child.add();
                index++;
            }
        }
    }

    /**
     * Loads an include file in to a child of this include node. This may run on a background thread, and does not suppress
     * changes; that is up to the invoker.
     * @param documentResource include file
     * @return {@code true} if the include was loaded or failed to load, {@code false} if there is no node with which the
     *         include can be loaded and children should be added as for any other node
     */
    private boolean loadInclude(final DocumentResource documentResource)
    {
        try
        {
            Document document = DocumentReader.open(documentResource);
            Node xsdIncludeNode = document.getFirstChild();
            String nameXml = Schema.stripOts(xsdIncludeNode.getNodeName());
            // Load the include file in to a node with semantics equal to a sibling with the same name. E.g. an include
            // with a main <ots:GtuTypes> tag can be loaded by an include next to a GtuTypes node.
            for (XsdTreeNode sibling : this.parent.children)
            {
                if (sibling.isRelevantNode(nameXml))
                {
                    XsdTreeNode child = new XsdTreeNode(this, sibling.xsdNode, sibling.hiddenNodes, sibling.referringXsdNode);
                    child.isIncluded = true;
                    this.children.add(child);
                    getRoot().fireEvent(XsdTreeNodeRoot.NODE_CREATED,
                            new Object[] {child, child.parent, child.parent.children.indexOf(child)});
                    getRoot().getWorker().addProgressTotal(document.getElementsByTagName("*").getLength());
                    child.loadXmlNodes(xsdIncludeNode);
                    return true;
                }
            }
        }
        catch (SAXException | IOException | ParserConfigurationException exception)
        {
            return true;
        }
        return false;
    }

    /**
     * Returns the parent node.
     * @return parent node, is {@code null} for the root.
     */
    public XsdTreeNode getParent()
    {
        return this.parent;
    }

    /**
     * Set replay such that assured children are from replay, rather than model.
     * @param replay replay
     */
    static void setReplaying(final boolean replay)
    {
        replaying = replay;
        if (!replay)
        {
            List<XsdTreeNode> nodes = new ArrayList<>(PLACEHOLDERS);
            PLACEHOLDERS.clear();
            for (XsdTreeNode node : nodes)
            {
                if (node.placeholderChildren && node.parent != null)
                {
                    node.assureChildren();
                }
            }
        }
    }

    // ====== Attributes ======

    /**
     * Finds all attributes that meet the following structure. Also finds the most specific description found in the type
     * inheritance for attributes along the way.
     *
     * <pre>
     * &lt;xsd:element ...&gt;
     *   ...
     *   &lt;xsd:complexType&gt;
     *     ...
     *     &lt;xsd:attribute name="NAME" use="USE" ...&gt;
     *     ...
     *   &lt;/xsd:complexType&gt;
     *   ...
     * &lt;/xsd:element&gt;
     * </pre>
     */
    private synchronized void assureAttributesAndDescription()
    {
        if (this.attributeNodes != null)
        {
            return;
        }
        this.attributeNodes = new ArrayList<>();
        this.attributeValues = new ArrayList<>();
        this.attributeValid = new ArrayList<>();
        this.attributeInvalidMessage = new ArrayList<>();
        this.description = NodeAnnotation.DESCRIPTION.get(getRelevantNode()).orElse(null);
        int descriptionSpecificity = this.description != null ? 0 : Integer.MIN_VALUE;
        Node complexType =
                (this.xsdNode.getNodeName().equals("xsd:complexType") || this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
                        ? this.xsdNode : DocumentReader.getChild(this.xsdNode, "xsd:complexType").orElse(null);
        if (complexType != null && this.xsdNode.hasChildNodes())
        {
            findAttributesAndDescription(complexType, -1, descriptionSpecificity);
        }
    }

    /**
     * Finds attributes in a recursive way, looking up base types. Also finds the most specific node description. Multiple
     * descriptions may exist at the same specificity, in which case it is arbitrary which description is used. Note that the
     * recursion moves to less specific types (e.g. from a type to what a type extends from).
     * @param node node.
     * @param nodeSpecificity specificity of node, reflects layers, used to find the most specific description.
     * @param descriptionSpecificity specificity of current description
     */
    private void findAttributesAndDescription(final Node node, final int nodeSpecificity, final int descriptionSpecificity)
    {
        Optional<String> descript = NodeAnnotation.DESCRIPTION.get(node);
        int updatedDescriptionSpecificity = descriptionSpecificity;
        if (descript.isPresent() && descriptionSpecificity < nodeSpecificity)
        {
            updatedDescriptionSpecificity = nodeSpecificity;
            this.description = descript.get();
        }
        for (int childIndex = 0; childIndex < node.getChildNodes().getLength(); childIndex++)
        {
            Node child = node.getChildNodes().item(childIndex);
            if (child.getNodeName().equals("xsd:attribute"))
            {
                if (DocumentReader.getAttribute(child, "name").isPresent())
                {
                    this.attributeNodes.add(child);
                    this.attributeValues.add(null);
                    this.attributeValid.add(null);
                    this.attributeInvalidMessage.add(null);

                    // attribute whitespace
                    // XiIncludeNode attributes (File, Fallback) are synthetic model attributes and have no whitespace
                    if (!node.equals(XiIncludeNode.XI_INCLUDE))
                    {
                        Whitespace attributeWhiteSpace = ValueValidator.getWhiteSpace(child, this.schema);
                        if (!attributeWhiteSpace.equals(Whitespace.NONE))
                        {
                            if (this.attributeWhiteSpaces == null)
                            {
                                this.attributeWhiteSpaces = new LinkedHashMap<>();
                            }
                            int attributeIndex = this.attributeNodes.size() - 1;
                            this.attributeWhiteSpaces.put(attributeIndex, attributeWhiteSpace);
                        }
                    }
                }
                else
                {
                    Optional<String> ref = DocumentReader.getAttribute(child, "ref");
                    if (ref.isPresent())
                    {
                        throw new IllegalStateException(
                                "An xsd:attribute refers to type " + ref + " but attribute references are not supported.");
                    }
                }
            }
            if (child.getNodeName().equals("xsd:complexContent") || child.getNodeName().equals("xsd:simpleContent"))
            {
                Optional<Node> extension = DocumentReader.getChild(child, "xsd:extension");
                if (extension.isPresent())
                {
                    findAttributesAndDescription(extension.get(), nodeSpecificity - 1, updatedDescriptionSpecificity);
                    String base = DocumentReader.getAttribute(extension.get(), "base").get();
                    Optional<Node> baseNode = this.schema.getType(base);
                    if (baseNode.isPresent())
                    {
                        findAttributesAndDescription(baseNode.get(), nodeSpecificity - 2, updatedDescriptionSpecificity);
                    }
                }
                Optional<Node> restriction = DocumentReader.getChild(child, "xsd:restriction");
                if (restriction.isPresent())
                {
                    String base = DocumentReader.getAttribute(restriction.get(), "base").get();
                    Optional<Node> baseNode = this.schema.getType(base);
                    if (baseNode.isPresent())
                    {
                        findAttributesAndDescription(baseNode.get(), nodeSpecificity - 2, descriptionSpecificity);
                    }
                }
            }
        }
    }

    /**
     * Returns the number of attributes.
     * @return number of attributes.
     */
    public int attributeCount()
    {
        assureAttributesAndDescription();
        return this.attributeNodes.size();
    }

    /**
     * Returns the attributes at given index.
     * @param index attribute index.
     * @return attribute node.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public Node getAttributeNode(final int index)
    {
        assureAttributesAndDescription();
        Objects.checkIndex(index, attributeCount());
        return this.attributeNodes.get(index);
    }

    /**
     * Sets an attribute value.
     * @param index index of the attribute.
     * @param value value of the attribute.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    public void setAttributeValue(final int index, final String value)
    {
        Objects.checkIndex(index, attributeCount());
        String previous = this.attributeValues.get(index);
        String next = parseAttributeValue(index, value);
        if (!XsdTreeNodeUtil.valuesAreEqual(previous, next))
        {
            this.attributeValues.set(index, next);
            if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
            {
                removeChildren();
                assureChildren(true); // user changed the file; may load behind a modal dialog
            }
            invalidate();
            fireEvent(ATTRIBUTE_CHANGED, new Object[] {this, getAttributeNameByIndex(index), previous});
        }
    }

    /**
     * Parses a candidate attribute value with the whitespace rules of the attribute.
     * @param index attribute index
     * @param value candidate value
     * @return parsed value, or {@code null} if the value is empty or equals the default boolean value
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    private String parseAttributeValue(final int index, final String value)
    {
        Whitespace whitespace = this.attributeWhiteSpaces == null ? Whitespace.NONE
                : this.attributeWhiteSpaces.getOrDefault(index, Whitespace.NONE);
        String next = whitespace.parse(value);
        boolean isDefaultBoolean = false;
        if ("xsd:boolean".equals(DocumentReader.getAttribute(this.attributeNodes.get(index), "type").orElse(null)))
        {
            Optional<String> defaultValue = getDefaultAttributeValue(index);
            isDefaultBoolean = defaultValue.isPresent() && defaultValue.get().equals(next);
        }
        return next == null || next.isEmpty() || isDefaultBoolean ? null : next;
    }

    /**
     * Returns the default value for the attribute.
     * @param index attribute index.
     * @return default value for the attribute, empty if there is no default value.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public Optional<String> getDefaultAttributeValue(final int index)
    {
        assureAttributesAndDescription();
        Objects.checkIndex(index, attributeCount());
        Optional<String> appInfoDefault =
                DocumentReader.NodeAnnotation.APPINFO_DEFAULT_VALUE.get(this.attributeNodes.get(index));
        if (appInfoDefault.isPresent())
        {
            return appInfoDefault;
        }
        return DocumentReader.getAttribute(this.attributeNodes.get(index), "default");
    }

    /**
     * Sets an attribute value.
     * @param name name of the attribute.
     * @param value value of the attribute.
     * @throws NoSuchElementException when the attribute is not in this node.
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    public void setAttributeValue(final String name, final String value)
    {
        setAttributeValue(getAttributeIndexByName(name), value);
    }

    /**
     * Returns an attribute value.
     * @param index index of the attribute.
     * @return value of the attribute.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public String getAttributeValue(final int index)
    {
        assureAttributesAndDescription();
        Objects.checkIndex(index, attributeCount());
        return this.attributeValues.get(index);
    }

    /**
     * Returns an attribute value.
     * @param attribute name of the attribute.
     * @return value of the attribute.
     * @throws NoSuchElementException when the attribute is not in this node.
     */
    public String getAttributeValue(final String attribute)
    {
        assureAttributesAndDescription();
        return this.attributeValues.get(getAttributeIndexByName(attribute));
    }

    /**
     * Returns the attribute value if there is one, otherwise the default attribute value if there is one, otherwise
     * {@code null}.
     * @param index index of the attribute
     * @return the attribute value if there is one, otherwise the default attribute value if there is one, otherwise
     *         {@code null}
     */
    public String getAttributeValueOrDefault(final int index)
    {
        return getAttributeValue(index) != null ? getAttributeValue(index) : getDefaultAttributeValue(index).orElse(null);
    }

    /**
     * Returns the attribute value if there is one, otherwise the default attribute value if there is one.
     * @param attribute name of the attribute
     * @return the attribute value if there is one, otherwise the default attribute value if there is one
     */
    public String getAttributeValueOrDefault(final String attribute)
    {
        return getAttributeValueOrDefault(getAttributeIndexByName(attribute));
    }

    /**
     * Returns the evaluated value of an attribute. Expressions are evaluated, and the resulting value is unmarshaled to the
     * given type.
     * @param <T> type of the value after evaluation.
     * @param attribute name of the attribute.
     * @param clazz class to interpret and evaluate the value as.
     * @return evaluated attribute value, or {@code null} if the value is missing or invalid.
     */
    public <T> T evaluateAttribute(final String attribute, final Class<T> clazz)
    {
        return Adapters.parseOrNull(getRoot().getEval(), getAttributeValueOrDefault(getAttributeIndexByName(attribute)), clazz);
    }

    /**
     * Returns the index of the named attribute.
     * @param attribute attribute name.
     * @return index of the named attribute.
     * @throws NoSuchElementException when the attribute is not in this node.
     */
    public int getAttributeIndexByName(final String attribute)
    {
        assureAttributesAndDescription();
        if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
        {
            switch (attribute)
            {
                case "File":
                    return 0;
                case "Fallback":
                    return 1;
                default:
                    throw new NoSuchElementException("Attribute " + attribute + " is not in node " + getNodeName() + ".");
            }
        }
        for (int index = 0; index < this.attributeNodes.size(); index++)
        {
            Node attr = this.attributeNodes.get(index);
            if (attribute.equals(DocumentReader.getAttribute(attr, "name").orElse(null)))
            {
                return index;
            }
        }
        throw new NoSuchElementException("Attribute " + attribute + " is not in node " + getNodeName() + ".");
    }

    /**
     * Returns the name of the indexed attribute.
     * @param index attribute index.
     * @return name of the indexed attribute.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public String getAttributeNameByIndex(final int index)
    {
        Objects.checkIndex(index, attributeCount());
        return DocumentReader.getAttribute(this.attributeNodes.get(index), "name").get();
    }

    /**
     * Returns whether this node has an attribute with given name.
     * @param attribute attribute name.
     * @return whether this node has an attribute with given name.
     */
    public boolean hasAttribute(final String attribute)
    {
        assureAttributesAndDescription();
        for (int index = 0; index < this.attributeNodes.size(); index++)
        {
            Node attr = this.attributeNodes.get(index);
            if (attribute.equals(DocumentReader.getAttribute(attr, "name").orElse(null)))
            {
                return true;
            }
        }
        return false;
    }

    // ====== GUI interaction ======

    /**
     * Returns whether the node is active. If not, it only exists to show the user what type of node may be created here.
     * @return whether the node is active.
     */
    public boolean isActive()
    {
        return this.active;
    }

    /**
     * Sets this node to be active if it is not already. If this node is the selected node within a choice, it also activates
     * all other options of the choice. For include nodes, or the included child nodes, activation is cascaded down the tree.
     */
    public void setActive()
    {
        if (!this.active)
        {
            this.active = true;
            if (this.deactivated)
            {
                if (this.children != null && (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE) || this.isIncluded))
                {
                    // included children
                    for (XsdTreeNode child : this.children)
                    {
                        child.setActive();
                    }
                }
                if (this.choice != null && this.equals(this.choice.selected))
                {
                    this.choice.active = true;
                }
                invalidate();
                fireEvent(new Event(XsdTreeNodeRoot.ACTIVATION_CHANGED, new Object[] {this, true}));
                return; // deactivated from an active state in the past; all parts below are already in place
            }
            this.children = null;
            this.attributeNodes = null;
            this.isIdentifiable = null;
            this.isEditable = null;
            assureAttributesAndDescription();
            assureChildren();
            if (this.choice != null && this.equals(this.choice.selected))
            {
                this.choice.active = true;
                for (XsdTreeNode option : this.choice.options)
                {
                    if (!option.equals(this))
                    {
                        option.setActive();
                    }
                }
            }
            if (isEditable())
            {
                this.whiteSpace = ValueValidator.getWhiteSpace(getRelevantNode(), this.schema);
            }
            invalidate();
            fireEvent(new Event(XsdTreeNodeRoot.ACTIVATION_CHANGED, new Object[] {this, true}));
        }
    }

    /**
     * Deactivates this node if it is not already. This does not remove child nodes but only sets a boolean toggle. For include
     * nodes, or the included child nodes, deactivation is cascaded down the tree.
     */
    public void setInactive()
    {
        if (this.active)
        {
            this.deactivated = true;
            this.active = false;
            invalidate();
            fireEvent(new Event(XsdTreeNode.ACTIVATION_CHANGED, new Object[] {this, false}));
            // included children
            if (this.children != null && (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE) || this.isIncluded))
            {
                for (XsdTreeNode child : this.children)
                {
                    child.setInactive();
                }
            }
        }
    }

    /**
     * Returns whether this node has an attribute named "Id". For inactive nodes {@code false} is returned as no id is editable.
     * @return whether this node has an attribute named "Id".
     */
    public boolean isIdentifiable()
    {
        if (!this.active)
        {
            return false;
        }
        if (this.isIdentifiable == null)
        {
            assureAttributesAndDescription();
            for (int index = 0; index < attributeCount(); index++)
            {
                Node node = this.attributeNodes.get(index);
                if ("Id".equals(DocumentReader.getAttribute(node, "name").orElse(null)))
                {
                    this.isIdentifiable = true;
                    this.idIndex = index;
                    return true;
                }
            }
            this.isIdentifiable = false;
        }
        return this.isIdentifiable;
    }

    /**
     * Sets the value for an attribute with name "Id".
     * @param id value to set.
     * @throws NoSuchElementException when the node has no id attribute
     */
    public void setId(final String id)
    {
        Throw.when(!isIdentifiable(), NoSuchElementException.class, "Node is non-identifiable.");
        setAttributeValue(this.idIndex, id);
    }

    /**
     * Returns the value of an attribute with name "Id".
     * @return value of an attribute with name "Id".
     * @throws NoSuchElementException when the node has no id attribute
     */
    public String getId()
    {
        Throw.when(!isIdentifiable(), NoSuchElementException.class, "Getting id from non-identifiable node.");
        return this.attributeValues.get(this.idIndex);
    }

    /**
     * Returns whether this node is editable; i.e. whether a value can be set on the node, i.e. has a simple value, e.g.
     * &lt;Node&gt;Simple value&lt;/Node&gt;. For inactive nodes {@code false} is returned as no value is editable.
     * @return whether this node is editable, i.e. whether a value can be set on the node.
     */
    public boolean isEditable()
    {
        if (!this.active)
        {
            return false;
        }
        if (this.isEditable == null)
        {
            this.isEditable = XsdTreeNodeUtil.isEditable(this.xsdNode, this.schema);
        }
        return this.isEditable;
    }

    /**
     * Sets the value on this node.
     * @param value value to set.
     */
    public void setValue(final String value)
    {
        Throw.when(!isEditable(), IllegalStateException.class,
                "Node is not an xsd:simpleType or xsd:complexType with xsd:simpleContent, hence no value is allowed.");
        String previous = this.value;
        String next = parseNodeValue(value);
        if (!XsdTreeNodeUtil.valuesAreEqual(previous, next))
        {
            this.value = next;
            invalidate();
            fireEvent(new Event(VALUE_CHANGED, new Object[] {this, previous}));
        }
    }

    /**
     * Parses a candidate node value with the whitespace rules of the node.
     * @param value candidate value
     * @return parsed value, or {@code null} if the value is empty
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    private String parseNodeValue(final String value)
    {
        Whitespace whitespace = this.whiteSpace == null ? Whitespace.NONE : this.whiteSpace;
        String next = whitespace.parse(value);
        return next == null || next.isEmpty() ? null : next;
    }

    /**
     * Returns the value of this node.
     * @return value of this node.
     */
    public String getValue()
    {
        return this.value;
    }

    /**
     * Returns the default value for the element, if any.
     * @return default value for the element
     */
    public Optional<String> getDefaultValue()
    {
        Optional<String> appInfoDefault = DocumentReader.NodeAnnotation.APPINFO_DEFAULT_VALUE.get(getRelevantNode());
        if (appInfoDefault.isPresent())
        {
            return appInfoDefault;
        }
        return DocumentReader.getAttribute(getRelevantNode(), "default");
    }

    /**
     * Returns the value if there is one, otherwise the default value if there is one, otherwise {@code null}.
     * @return the value if there is one, otherwise the default value if there is one, otherwise {@code null}
     */
    public String getValueOrDefault()
    {
        return getValue() != null ? getValue() : getDefaultValue().orElse(null);
    }

    /**
     * Returns the evaluated value of this node. Expressions are evaluated, and the resulting value is unmarshaled to the given
     * type.
     * @param <T> type of the value after evaluation.
     * @param clazz class to interpret and evaluate the value as.
     * @return evaluated value, or {@code null} if the value is missing or invalid.
     */
    public <T> T evaluateValue(final Class<T> clazz)
    {
        return Adapters.parseOrNull(getRoot().getEval(), getValueOrDefault(), clazz);
    }

    /**
     * Returns whether this node exists as its loaded from an include.
     * @return whether this node exists as its loaded from an include.
     */
    public boolean isIncluded()
    {
        return this.isIncluded;
    }

    /**
     * Returns whether a node of the same type may be added next to this node under the parent. This is based on maxOccurs.
     * @return whether a node of the same type may be added next to this node under the parent.
     */
    public boolean isAddable()
    {
        return isActive() && (this.maxOccurs == -1 || (this.parent != null && siblingPositions().size() < this.maxOccurs));
    }

    /**
     * Adds a node of similar type next to this node under the parent. If the node is a choice, the same selected option will be
     * set in the added node. In this way the user sees that node option copied.
     * @return added node.
     */
    public XsdTreeNode add()
    {
        if (this.choice != null)
        {
            int index = this.parent.children.indexOf(this) + 1;
            XsdTreeNode node = new XsdTreeNode(this.choice.parent, this.choice.xsdNode, this.choice.hiddenNodes,
                    this.choice.referringXsdNode);
            getRoot().fireEvent(XsdTreeNodeRoot.NODE_CREATED,
                    new Object[] {node, node.parent, node.parent.children.indexOf(node)});
            node.createOptions();
            int indexSelected = this.choice.options.indexOf(this.choice.selected);
            XsdTreeNode selectedOption = node.options.get(indexSelected);
            node.choice.setOption(selectedOption);
            int movedFrom = this.parent.children.indexOf(selectedOption);
            this.parent.children.remove(selectedOption); // needs to be at the right index
            this.parent.children.add(index, selectedOption);
            if (movedFrom != index)
            {
                selectedOption.fireEvent(MOVED, new Object[] {selectedOption, movedFrom, index});
            }
            node.options.get(indexSelected).setActive();
            return selectedOption;
        }
        else
        {
            int index = this.parent.children.indexOf(this) + 1;
            XsdTreeNode node = new XsdTreeNode(this.parent, this.xsdNode, this.hiddenNodes, this.referringXsdNode);
            this.parent.children.add(index, node);
            node.active = true;
            getRoot().fireEvent(XsdTreeNodeRoot.NODE_CREATED,
                    new Object[] {node, node.parent, node.parent.children.indexOf(node)});
            return node;
        }
    }

    /**
     * Creates a full copy of this node, next to this node under the same parent.
     * @return newly created node.
     */
    public XsdTreeNode duplicate()
    {
        return duplicate(this.parent);
    }

    /**
     * Duplicates this node, but under the given parent node.
     * @param newParent parent node.
     * @return newly created node.
     */
    public XsdTreeNode duplicate(final XsdTreeNode newParent)
    {
        int index = Math.min(this.parent.children.indexOf(this) + 1, newParent.children.size());
        return createCopy(newParent, index);
    }

    /**
     * Creates a copy of this node under the given parent, at the given index. The node is inserted and its creation event is
     * fired before any of its state is copied, so listeners can track all subsequent changes.
     * @param newParent parent for the copy.
     * @param index index in the parent at which to insert the visible copy.
     * @return newly created node.
     */
    public XsdTreeNode createCopy(final XsdTreeNode newParent, final int index)
    {
        XsdTreeNode copyNode = createCopyStructure(newParent, index);
        copyStateInto(copyNode);
        return copyNode;
    }

    /**
     * Returns whether this node can contain the information of the given node. This only checks equivalence of the underlying
     * XSD nodes, or equivalence of the referring XSD nodes.
     * @param copied node that was copied, and may be pasted/inserted here.
     * @return whether this node can contain the information of the given node.
     */
    public boolean canContain(final XsdTreeNode copied)
    {
        return this.xsdNode == copied.xsdNode || (this.referringXsdNode != null && copied.referringXsdNode != null
                && DocumentReader.getAttribute(this.referringXsdNode, "type").isPresent()
                && DocumentReader.getAttribute(this.referringXsdNode, "type").get()
                        .equals(DocumentReader.getAttribute(copied.referringXsdNode, "type").orElse(null)));
    }

    /**
     * Copies the state of this node into an existing node. The target is assumed to be part of the tree already, so its
     * creation event has been fired and listeners can track the changes made here.
     * @param copyNode node to copy data in to.
     */
    public void copyInto(final XsdTreeNode copyNode)
    {
        if (this.equals(copyNode))
        {
            return;
        }
        copyStateInto(copyNode);
    }

    /**
     * Creates the structure of a copy, without copying value, attributes or children. Any creation event for the copy, or for
     * options created as part of its structure, is fired before the other events for those nodes.
     * @param newParent parent for the copy.
     * @param index index in the parent at which to insert the visible copy.
     * @return newly created visible node.
     */
    private XsdTreeNode createCopyStructure(final XsdTreeNode newParent, final int index)
    {
        if (this.choice != null)
        {
            return createChoiceCopyStructure(newParent, index);
        }
        XsdTreeNode node = new XsdTreeNode(newParent, this.xsdNode, this.hiddenNodes, this.referringXsdNode);
        newParent.children.add(index, node);
        newParent.getRoot().fireEvent(XsdTreeNodeRoot.NODE_CREATED,
                new Object[] {node, node.parent, node.parent.children.indexOf(node)});
        return node;
    }

    /**
     * Creates a choice wrapper with options for a copy. The option corresponding to this node is selected and returned as the
     * visible copy.
     * @param newParent parent for the copy.
     * @param index index in the parent at which to insert the selected option.
     * @return visible selected option.
     */
    private XsdTreeNode createChoiceCopyStructure(final XsdTreeNode newParent, final int index)
    {
        XsdTreeNode choiceNode =
                new XsdTreeNode(newParent, this.choice.xsdNode, this.choice.hiddenNodes, this.choice.referringXsdNode);
        newParent.getRoot().fireEvent(XsdTreeNodeRoot.NODE_CREATED,
                new Object[] {choiceNode, choiceNode.parent, choiceNode.parent.children.indexOf(choiceNode)});
        choiceNode.createOptions();
        XsdTreeNode selectedOption = choiceNode.options.get(this.choice.options.indexOf(this));
        for (int optionIndex = 0; optionIndex < choiceNode.options.size(); optionIndex++)
        {
            XsdTreeNode option = choiceNode.options.get(optionIndex);
            XsdTreeNode sourceOption = this.choice.options.get(optionIndex);
            option.minOccurs = sourceOption.minOccurs;
            option.maxOccurs = sourceOption.maxOccurs;
        }
        choiceNode.setOption(selectedOption);
        int movedFrom = newParent.children.indexOf(selectedOption);
        if (movedFrom != index)
        {
            selectedOption.move(index - movedFrom);
        }
        for (int optionIndex = 0; optionIndex < choiceNode.options.size(); optionIndex++)
        {
            XsdTreeNode option = choiceNode.options.get(optionIndex);
            if (!option.equals(selectedOption) && this.choice.options.get(optionIndex).active && !option.active)
            {
                option.setActive();
            }
        }
        if (this.active)
        {
            selectedOption.setActive();
        }
        return selectedOption;
    }

    /**
     * Copies activation, value, attributes and children into the given node, using event-firing methods. The target's
     * include-state is left untouched.
     * @param copyNode node to copy data in to.
     */
    private void copyStateInto(final XsdTreeNode copyNode)
    {
        if (this.active)
        {
            copyNode.setActive();
        }
        if (copyNode.isEditable())
        {
            copyNode.setValue(this.getValue());
        }
        copyNode.assureAttributesAndDescription();
        for (int index = 0; index < attributeCount(); index++)
        {
            copyNode.setAttributeValue(index, this.getAttributeValue(index));
        }
        copyChildrenInto(copyNode);
    }

    /**
     * Replaces copyNode's children with duplicates of this node's children.
     * @param copyNode node to copy children in to
     */
    private void copyChildrenInto(final XsdTreeNode copyNode)
    {
        // remove existing children of target (relevant for paste/overwrite scenarios)
        XsdTreeNodeRoot root = copyNode.getRoot();
        if (copyNode.children != null)
        {
            while (!copyNode.children.isEmpty())
            {
                XsdTreeNode child = copyNode.children.remove(0);
                root.fireEvent(XsdTreeNodeRoot.NODE_REMOVED, new Object[] {child, copyNode, 0});
                child.parent = null;
            }
        }
        else
        {
            copyNode.children = new ArrayList<>();
        }
        if (this.children != null)
        {
            for (int index = 0; index < this.children.size(); index++)
            {
                this.children.get(index).createCopy(copyNode, index);
            }
        }
    }

    /**
     * Returns whether this node may be removed without violating "minOccurs" constraints, including deactivating nodes with
     * minOccurs = 0.
     * @return whether this node may be removed without violating "minOccurs" constraints.
     */
    public boolean isRemovable()
    {
        return isActive() && siblingPositions().size() > this.minOccurs;
    }

    /**
     * Removes this node from the tree structure. For nodes with minOccurs = 0 that are the last of their type in the context of
     * their parent, the node is deactivated rather than removed. This method also explicitly removes all children nodes
     * recursively.
     */
    public final void remove()
    {
        int numberOfTypeOrChoiceInParent = siblingPositions().size();
        if (this.minOccurs == 0 && numberOfTypeOrChoiceInParent == 1 && !this.isIncluded)
        {
            setInactive();
            return;
        }
        if (this.choice != null && this.equals(this.choice.selected))
        {
            for (XsdTreeNode option : this.choice.options)
            {
                if (!option.equals(this))
                {
                    option.remove();
                }
            }
        }
        removeChildren();
        XsdTreeNode parentNode = this.parent;
        int index = this.parent.children.indexOf(this);
        this.parent.children.remove(this);
        XsdTreeNodeRoot root = getRoot(); // can't get it later as we set parent to null
        root.fireEvent(XsdTreeNodeRoot.NODE_REMOVED, new Object[] {this, parentNode, index});
        this.parent = null;
    }

    /**
     * Removes all children.
     */
    private void removeChildren()
    {
        if (this.children != null)
        {
            // copy to prevent ConcurrentModificationException as child removes itself from this node
            for (XsdTreeNode child : new ArrayList<>(this.children))
            {
                child.remove();
            }
            // only inactive optional nodes survive; keep them so undo restores the complete list
            this.children = this.children.isEmpty() ? null : this.children;
        }
    }

    /**
     * Returns whether the node can be moved up in the parent.
     * @return whether the node can be moved up in the parent.
     */
    public boolean canMoveUp()
    {
        List<Integer> positions = siblingPositions();
        return !positions.isEmpty() && this.parent.children.indexOf(this) > positions.get(0);
    }

    /**
     * Returns whether the node can be moved down in the parent.
     * @return whether the node can be moved down in the parent.
     */
    public boolean canMoveDown()
    {
        List<Integer> positions = siblingPositions();
        // In case of Java 21: ... < positions.getLast();
        return !positions.isEmpty() && this.parent.children.indexOf(this) < positions.get(positions.size() - 1);
    }

    /**
     * Returns an ordered list of indices within the parent's child list, regarding sibling nodes of the same type. What is
     * considered the same type differs between a choice node, and a regular node. In case of a choice, all siblings that have a
     * type equal to <i>any</i> of the choice options, are considered siblings. They are all instances of the same choice,
     * although they are different options. If the siblings are not consecutive within the parent, nor are the returned indices.
     * @return list of indices within the parents child list, regarding sibling nodes of the same type.
     */
    private List<Integer> siblingPositions()
    {
        List<Integer> siblingPositions = new ArrayList<>();
        if (this.parent == null)
        {
            return siblingPositions;
        }
        if (this.choice != null)
        {
            for (int index = 0; index < this.parent.children.size(); index++)
            {
                for (XsdTreeNode option : this.choice.options)
                {
                    if (XsdTreeNodeUtil.haveSameType(option, this.parent.children.get(index)))
                    {
                        siblingPositions.add(index);
                        break;
                    }
                }
            }
        }
        else
        {
            for (int index = 0; index < this.parent.children.size(); index++)
            {
                if (XsdTreeNodeUtil.haveSameType(this, this.parent.children.get(index)))
                {
                    siblingPositions.add(index);
                }
            }
        }
        return siblingPositions;
    }

    /**
     * Move the node to a different position in the parent, relative to the current position. It is not checked whether this is
     * allowed.
     * @param down number of moves down. May be negative for up.
     */
    public void move(final int down)
    {
        int oldIndex = this.parent.children.indexOf(this);
        this.parent.children.remove(this);
        int newIndex = oldIndex + down;
        this.parent.children.add(newIndex, this);
        fireEvent(MOVED, new Object[] {this, oldIndex, newIndex});
    }

    /**
     * Returns the minimum number of this element under the parent node, as defined in minOccurs in XSD.
     * @return minimum number of this element under the parent node, as defined in minOccurs in XSD.
     */
    public int minOccurs()
    {
        return this.minOccurs;
    }

    /**
     * Returns the maximum number of this element under the parent node, as defined in maxOccurs in XSD. The XSD value
     * "unbounded" results in a value of -1.
     * @return maximum number of this element under the parent node, as defined in maxOccurs in XSD.
     */
    public int maxOccurs()
    {
        return this.maxOccurs;
    }

    /**
     * Returns the base type of the attribute, e.g. xsd:double.
     * @param index attribute index.
     * @return base type of the attribute, e.g. xsd:double.
     */
    public String getAttributeBaseType(final int index)
    {
        if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
        {
            return "xsd:anyURI";
        }
        return ValueValidator.getBaseType(this.attributeNodes.get(index), this.schema);
    }

    /**
     * Returns whether this node is of the type defined by the path.
     * @param path path of the type in dotted xpath notation, e.g. "SignalGroup.TrafficLight".
     * @return whether this node is of the type defined by the path.
     */
    public boolean isType(final String path)
    {
        boolean isType = getPathString().endsWith("." + path);
        if (isType)
        {
            return isType;
        }
        int dot = path.lastIndexOf(".");
        if (dot > -1)
        {
            if (this.parent == null)
            {
                return false; // Node was deleted, but is still visible in the GUI tree for a moment
            }
            isType = isType(path.substring(dot + 1)) && this.parent.isType(path.substring(0, dot));
            if (isType)
            {
                return isType;
            }
        }
        return this.schema.isType(this.xsdNode, path);
    }

    // ====== Expression ======

    /**
     * Returns whether the value, any of the attributes, or any of the sub-elements, has an expression.
     * @return whether the node has an expression.
     */
    public boolean hasExpression()
    {
        if (!this.active)
        {
            return false;
        }
        if (valueIsExpression())
        {
            return true;
        }
        for (int index = 0; index < attributeCount(); index++)
        {
            if (attributeIsExpression(index))
            {
                return true;
            }
        }
        if (this.children != null)
        {
            for (XsdTreeNode child : this.children)
            {
                if (child.hasExpression())
                {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns whether the value is an expression.
     * @return whether the value is an expression.
     */
    public boolean valueIsExpression()
    {
        return this.value != null && this.value.startsWith("{") && this.value.endsWith("}");
    }

    /**
     * Returns whether the Id is an expression.
     * @return whether the Id is an expression.
     * @throws NoSuchElementException when the node has no id attribute
     */
    public boolean idIsExpression()
    {
        Throw.when(!isIdentifiable(), NoSuchElementException.class, "Node is non-identifiable.");
        return attributeIsExpression(getAttributeIndexByName("Id"));
    }

    /**
     * Returns whether the attribute is an expression.
     * @param index attribute index.
     * @return whether the attribute is an expression.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public boolean attributeIsExpression(final int index)
    {
        Objects.checkIndex(index, attributeCount());
        String attributeValue = this.attributeValues.get(index);
        return attributeValue != null && attributeValue.startsWith("{") && attributeValue.endsWith("}");
    }

    // ====== Consumers ======

    /**
     * A consumer can be set externally and will receive this node when its menu item is selected.
     * @param menuItem name of item as presented to the user.
     * @param consumer editor.
     */
    public void addConsumer(final String menuItem, final Consumer<XsdTreeNode> consumer)
    {
        this.consumers.put(menuItem, consumer);
    }

    /**
     * Returns whether this node has any consumers.
     * @return whether this node has any consumers.
     */
    public boolean hasConsumer()
    {
        return !this.consumers.isEmpty();
    }

    /**
     * Returns the menu items for which this node has consumers.
     * @return menu items for which this node has consumers.
     */
    public Set<String> getConsumerMenuItems()
    {
        return this.consumers.keySet();
    }

    /**
     * Triggers the node to be consumed.
     * @param menuItem menu item.
     * @throws IllegalArgumentException when there is no consumer for the given menu item
     */
    public void consume(final String menuItem)
    {
        Throw.when(!this.consumers.containsKey(menuItem), IllegalArgumentException.class, "Unable to consume node for %s.",
                menuItem);
        this.consumers.get(menuItem).accept(this);
    }

    // ====== String representations ======

    /**
     * Returns the name of this node, as appropriate in XML. Examples are Node, RoadLayout, and TacticalPlanner. Most typically
     * this is the "name" attribute of an xsd:element. In other cases it is the ref={ref} attribute of the referring
     * {@code Node}. In rare cases it is "xi:include".
     * @return name of this node, as appropriate in XML.
     */
    public String getNodeName()
    {
        Node node = getRelevantNode();
        Optional<String> ref = DocumentReader.getAttribute(node, "ref");
        if (ref.isPresent())
        {
            return Schema.stripOts(ref.get());
        }
        Optional<String> name = DocumentReader.getAttribute(node, "name");
        if (name.isPresent())
        {
            return Schema.stripOts(name.get());
        }
        return Schema.stripOts(node.getNodeName());
    }

    /**
     * Returns the description of this node.
     * @return description of this node, empty if there is none.
     */
    public Optional<String> getDescription()
    {
        if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE) && this.parent != null
                && "Definitions".equals(this.parent.getNodeName()))
        {
            return Optional.of(XsdTreeNodeUtil.DEFAULTS_DESCRIPTION);
        }
        assureAttributesAndDescription();
        if (this.description == null && isChoice())
        {
            this.choice.assureAttributesAndDescription();
            return Optional.ofNullable(this.choice.description);
        }
        return Optional.ofNullable(this.description);
    }

    /**
     * Returns a string that is the name of the node, without any additional information on id and additional string function.
     * @return string that is the name of the node.
     */
    public String getShortString()
    {
        if (this.options != null)
        {
            // this name may appear as part of a sequence which is an option for an xsd:choice or xsd:all
            return this.options.toString().toLowerCase();
        }
        if (this.xsdNode.getNodeName().equals("xsd:sequence"))
        {
            // this name may appear as an option for an xsd:choice or xsd:all
            StringBuilder stringBuilder = new StringBuilder();
            Node relevantNode = getRelevantNode();
            Optional<String> annotation = NodeAnnotation.APPINFO_NAME.get(relevantNode);
            if (annotation.isPresent())
            {
                stringBuilder.append(annotation.get());
            }
            else
            {
                stringBuilder.append("{");
                // no name for sequence specified in XSD, build one from child elements (per type to prevent repetition).
                Set<String> coveredTypes = new LinkedHashSet<>();
                String separator = "";
                boolean preActive = this.active; // need to make sure the element has children to get the names of
                this.active = true;
                assureChildren();
                if (getChildCount() == 1)
                {
                    stringBuilder.append(getChild(0).getShortString());
                }
                else
                {
                    for (XsdTreeNode child : this.children)
                    {
                        if (!coveredTypes.contains(child.getPathString()) || child.xsdNode.getNodeName().equals("xsd:sequence")
                                || child.xsdNode.getNodeName().equals("xsd:choice")
                                || child.xsdNode.getNodeName().equals("xsd:all"))
                        {
                            stringBuilder.append(separator).append(child.getShortString());
                            separator = XsdTreeNodeUtil.THIN_SPACE + "|" + XsdTreeNodeUtil.THIN_SPACE;
                            coveredTypes.add(child.getPathString());
                        }
                    }
                }
                this.active = preActive;
                stringBuilder.append("}");
            }
            if (stringBuilder.length() > MAX_OPTIONNAME_LENGTH)
            {
                return stringBuilder.substring(0, MAX_OPTIONNAME_LENGTH - 3) + "..}";
            }
            return stringBuilder.toString();
        }
        if (this.shortStringCache == null)
        {
            if (this.xsdNode.getNodeName().equals("xi:include"))
            {
                this.shortStringCache = "Include";
            }
            else
            {
                this.shortStringCache = OtsSimulationPanel.separatedName(getNodeName());
            }
        }
        return this.shortStringCache;
    }

    /**
     * This function can be set externally and supplies an additional {@code String} to clarify this node in the tree. It is
     * presented after the regular node name between parenthesis. E.g. "Od Options Item (Global)" indicating the applicability
     * of the option.
     * @param stringFunction Function&lt;XsdTreeNode, String&gt; string function.
     * @param overwrite overwrite existing. When {@code true}, a possible existing string function is overwritten.
     */
    @SuppressWarnings("hiddenfield")
    public void setStringFunction(final Function<XsdTreeNode, String> stringFunction, final boolean overwrite)
    {
        if (this.stringFunction == null || overwrite)
        {
            this.stringFunction = stringFunction;
        }
    }

    /**
     * Returns the path string of this element, e.g.&nbsp;"Ots.Definitions.RoadLayouts". This is used to identify each unique
     * type of element.
     * @return path string of this element, e.g. "Ots.Definitions.RoadLayouts".
     */
    public String getPathString()
    {
        return this.pathString;
    }

    /**
     * Returns the short string, appended with any additional information on id and optional string function.
     * @return short string, appended with any additional information on id and optional string function.
     */
    @Override
    public String toString()
    {
        StringBuilder string = new StringBuilder(getShortString());
        if (!this.active)
        {
            return string.toString();
        }
        if (isIdentifiable() && getId() != null && !getId().isEmpty())
        {
            string.append(XsdTreeNodeUtil.THIN_SPACE).append(getId()); // thin space
        }
        /*-
        if (this.minOccurs == this.maxOccurs)
        {
            string.append(" [").append(this.minOccurs).append("]");
        }
        else
        {
            string.append(" [").append(this.minOccurs).append("..")
                    .append(this.maxOccurs == -1 ? "\u221E" : Integer.toString(this.maxOccurs)).append("]"); // u221E = infinite
        }
        */
        if (this.stringFunction != null)
        {
            String v = this.stringFunction.apply(this);
            if (v != null)
            {
                string.append(XsdTreeNodeUtil.THIN_SPACE).append("(").append(v).append(")");
            }
        }
        return string.toString();
    }

    /**
     * Returns the result of the string function, of any.
     * @return result of the string function, of any
     */
    public Optional<String> getStringFunctionString()
    {
        if (this.stringFunction != null)
        {
            return Optional.ofNullable(this.stringFunction.apply(this));
        }
        return Optional.empty();
    }

    // ====== Restrictions ======

    /**
     * Returns all restrictions for Id attribute. These are not sorted and may contain duplicates. Id restrictions may be valid
     * if the Id field points to another element.
     * @return list of restrictions for the Id.
     */
    public List<String> getIdRestrictions()
    {
        return getAttributeRestrictions(this.idIndex);
    }

    /**
     * Returns all restrictions for the value. These are not sorted and may contain duplicates.
     * @return list of restrictions for the value.
     */
    public List<String> getValueRestrictions()
    {
        if ("ots:boolean".equals(DocumentReader.getAttribute(getRelevantNode(), "type").orElse(null)))
        {
            return List.of("true", "false");
        }
        List<String> valueOptions = getOptionsFromValidators(this.valueValidators);
        if (!valueOptions.isEmpty())
        {
            return valueOptions;
        }
        return XsdTreeNodeUtil.getOptionsFromRestrictions(ValueValidator.getRestrictions(this.xsdNode, this.schema));
    }

    /**
     * Returns all restrictions for the given attribute. These are not sorted and may contain duplicates.
     * @param index attribute number.
     * @return list of restrictions for the attribute.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public List<String> getAttributeRestrictions(final int index)
    {
        Objects.checkIndex(index, attributeCount());
        if ("ots:boolean".equals(DocumentReader.getAttribute(this.attributeNodes.get(index), "type").orElse(null)))
        {
            return List.of("true", "false");
        }
        if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE) && (index == 0 || index == 1))
        {
            return XsdTreeNodeUtil.getIncludeOptions();
        }
        String field = getAttributeNameByIndex(index);
        // Gather all validators on the attribute, and then their respective field objects
        Map<ValueValidator, Object> map = new LinkedHashMap<>();
        this.attributeValidators.computeIfAbsent(field, (f) -> new TreeSet<>())
                .forEach((v) -> map.put(v, this.attributeValidatorFields.get(field).get(v)));
        List<String> valueOptions = getOptionsFromValidators(map);
        // Accept empty list on include node, as getOptionsFromRestrictions() cannot deal with include nodes, who's attributes
        // (File and Fallback) have no options anyway.
        if (!valueOptions.isEmpty() || this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
        {
            return valueOptions;
        }
        return XsdTreeNodeUtil
                .getOptionsFromRestrictions(ValueValidator.getRestrictions(this.attributeNodes.get(index), this.schema));
    }

    /**
     * Returns options based on a set of validators. This is the intersection of options each validator allows.
     * @param validators validators and their respective fields.
     * @return list of options.
     */
    private List<String> getOptionsFromValidators(final Map<ValueValidator, Object> validators)
    {
        List<String> intersection = null;
        for (Entry<ValueValidator, Object> entry : validators.entrySet())
        {
            ValueValidator validator = entry.getKey();
            Optional<List<String>> valueOptions = validator.getOptions(this, entry.getValue());
            if (valueOptions.isPresent())
            {
                intersection = intersection == null ? valueOptions.get()
                        : intersection.stream().filter(valueOptions.get()::contains).collect(Collectors.toList());
            }
        }
        return intersection == null ? Collections.emptyList() : intersection;
    }

    // ====== Coupling ======

    /**
     * Returns all {@link KeyValidator}s that validate the given attribute, including keys with multiple fields.
     * @param attribute attribute name
     * @return key validators active on the attribute
     */
    public Set<KeyValidator> getKeyValidator(final String attribute)
    {
        Set<KeyValidator> result = new LinkedHashSet<>();
        SortedSet<ValueValidator> validators = this.attributeValidators.get(attribute);
        if (validators != null)
        {
            for (ValueValidator validator : validators)
            {
                if (validator instanceof KeyValidator keyValidator)
                {
                    result.add(keyValidator);
                }
            }
        }
        return result;
    }

    /**
     * Returns all {@link KeyValidator}s that validate the value of this node, including keys with multiple fields.
     * @return key validators active on the value
     */
    public Set<KeyValidator> getKeyValidator()
    {
        Set<KeyValidator> result = new LinkedHashSet<>();
        for (ValueValidator validator : this.valueValidators.keySet())
        {
            if (validator instanceof KeyValidator keyValidator)
            {
                result.add(keyValidator);
            }
        }
        return result;
    }

    /**
     * Returns whether the given Id candidate can be set without creating a duplicate key.
     * @param id candidate Id
     * @return whether the candidate is available as Id
     */
    public boolean canSetId(final String id)
    {
        return canSetAttributeValue("Id", id);
    }

    /**
     * Returns whether the given attribute candidate can be set without creating a duplicate key. All keys attached to the
     * attribute are checked, including composite keys.
     * @param attribute attribute name
     * @param candidate candidate value
     * @return whether the candidate is available on the attribute
     */
    public boolean canSetAttributeValue(final String attribute, final String candidate)
    {
        int index = getAttributeIndexByName(attribute);
        String parsed = parseAttributeValue(index, candidate);
        SortedSet<ValueValidator> validators = this.attributeValidators.get(attribute);
        if (validators == null)
        {
            return true;
        }
        for (ValueValidator validator : validators)
        {
            if (validator instanceof KeyValidator keyValidator
                    && !keyValidator.isAttributeValueAvailable(this, attribute, parsed))
            {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns whether the given value candidate can be set without creating a duplicate key. All keys attached to the value are
     * checked, including composite keys.
     * @param candidate candidate value
     * @return whether the candidate is available as value
     */
    public boolean canSetValue(final String candidate)
    {
        String parsed = parseNodeValue(candidate);
        for (ValueValidator validator : this.valueValidators.keySet())
        {
            if (validator instanceof KeyValidator keyValidator && !keyValidator.isValueAvailable(this, parsed))
            {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the node to which the value refers via a {@link CoupledValidator}.
     * @return node to which the value refers via a {@link CoupledValidator}, empty if no such node.
     */
    public Optional<XsdTreeNode> getCoupledNodeValue()
    {
        return Optional.ofNullable(getCoupledNode(this.valueValidators.keySet()));
    }

    /**
     * Returns the node to which an attribute refers via a {@link CoupledValidator}.
     * @param index index of the attribute.
     * @return node to which an attribute refers via a {@link CoupledValidator}, empty if no such node.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public Optional<XsdTreeNode> getCoupledNodeAttribute(final int index)
    {
        Objects.checkIndex(index, attributeCount());
        return getCoupledNodeAttribute(getAttributeNameByIndex(index));
    }

    /**
     * Returns the node to which an attribute refers via a {@link CoupledValidator}.
     * @param attribute attribute name.
     * @return node to which an attribute refers via a {@link CoupledValidator}, empty if no such node.
     */
    public Optional<XsdTreeNode> getCoupledNodeAttribute(final String attribute)
    {
        if (this.attributeValidators.containsKey(attribute))
        {
            return Optional.ofNullable(getCoupledNode(this.attributeValidators.get(attribute)));
        }
        return Optional.empty();
    }

    /**
     * Return coupled node via a coupled validator.
     * @param validators validators.
     * @return coupled node via a coupled validator, or {@code null} if no such node.
     */
    private XsdTreeNode getCoupledNode(final Set<ValueValidator> validators)
    {
        for (ValueValidator validator : validators)
        {
            if (validator instanceof CoupledValidator coupledValidator)
            {
                coupledValidator.validate(this); // to trigger finding the right node should value have changed
                return coupledValidator.getCoupledNode(this);
            }
        }
        return null;
    }

    // ====== Validation ======

    /**
     * Returns whether the contents of the attributes, value and other aspects of the node itself are valid. This excludes child
     * nodes.
     * @return whether the contents of the attributes, value and other aspects of the node itself are valid.
     */
    public boolean isSelfValid()
    {
        if (this.isSelfValid == null)
        {
            if (!this.active)
            {
                this.isSelfValid = true;
            }
            else if (reportInvalidNode().isPresent() || reportInvalidValue().isPresent())
            {
                this.isSelfValid = false;
            }
            else
            {
                boolean attributesValid = true;
                for (int index = 0; index < attributeCount(); index++)
                {
                    if (reportInvalidAttributeValue(index).isPresent())
                    {
                        attributesValid = false;
                        break;
                    }
                }
                this.isSelfValid = attributesValid;
            }
        }
        return this.isSelfValid;
    }

    /**
     * Returns whether the node, and all its children recursively, is valid. This means all required values are supplied, and
     * all supplied values comply to their respective types and constraints.
     * @return whether the node is valid.
     */
    public boolean isValid()
    {
        if (this.isValid == null)
        {
            if (!isActive())
            {
                this.isValid = true;
            }
            else if (!isSelfValid())
            {
                this.isValid = false;
            }
            else
            {
                boolean childrenValid = true;
                if (this.children != null)
                {
                    for (XsdTreeNode child : this.children)
                    {
                        if (!child.isValid())
                        {
                            childrenValid = false;
                        }
                    }
                }
                this.isValid = childrenValid;
            }
        }
        return this.isValid;
    }

    /**
     * Sets the valid status of this node and all parent nodes to unknown.
     */
    public void invalidate()
    {
        this.isSelfValid = null;
        this.isValid = null;
        if (this.parent != null)
        {
            this.parent.invalidate();
        }
        this.valueValid = null;
        this.valueInvalidMessage = null;
        this.nodeValid = null;
        this.nodeInvalidMessage = null;
        assureAttributesAndDescription();
        Collections.fill(this.attributeValid, null);
        Collections.fill(this.attributeInvalidMessage, null);
    }

    /**
     * Invalidates entire tree in a nested manner. Triggered after the path of the current file changes in the root node, or
     * similar events that can create invalid (or valid) nodes anywhere in the tree.
     */
    void invalidateAll()
    {
        if (this.children != null)
        {
            for (XsdTreeNode child : this.children)
            {
                child.invalidateAll();
            }
        }
        invalidate();
    }

    /**
     * Adds a validator for the node.
     * @param validator validator.
     * @throws IllegalStateException if a CoupledValidator is added while one was already added to the node before
     */
    public void addNodeValidator(final Function<XsdTreeNode, String> validator)
    {
        this.nodeValidators.add(validator);
    }

    /**
     * Adds a validator for the value. The field object is any object that is returned to the validator in its
     * {@code getOptions()} method, such that it can know for which field option values should be given.
     * @param validator validator.
     * @param field field.
     * @throws IllegalStateException if a CoupledValidator is added while one was already added to the value before
     */
    public void addValueValidator(final ValueValidator validator, final Object field)
    {
        Throw.when(validator instanceof CoupledValidator && coupledValidatorExists(this.valueValidators.keySet(), validator),
                IllegalStateException.class, "Adding %s to the node value of %s but a CoupledValidator already exists.",
                validator.getClass().getSimpleName(), getPathString());
        this.valueValidators.put(validator, field);
    }

    /**
     * Adds a validator for the value of an attribute.
     * @param attribute attribute name.
     * @param validator validator.
     * @throws IllegalStateException if a CoupledValidator is added while one was already added to the attribute before
     */
    public void addAttributeValidator(final String attribute, final ValueValidator validator)
    {
        addAttributeValidator(attribute, validator, null);
    }

    /**
     * Adds a validator for the value of an attribute. The field object is any object that is returned to the validator in its
     * {@link ValueValidator#getOptions} method, such that it can know for which field option values should be given.
     * @param attribute attribute name.
     * @param validator validator.
     * @param field field.
     * @throws IllegalStateException if a CoupledValidator is added while one was already added to the attribute before
     */
    public void addAttributeValidator(final String attribute, final ValueValidator validator, final Object field)
    {
        Throw.when(
                validator instanceof CoupledValidator
                        && coupledValidatorExists(this.attributeValidators.get(attribute), validator),
                IllegalStateException.class, "Adding %s to the attribute %s in %s but a CoupledValidator already exists.",
                validator.getClass().getSimpleName(), attribute, getPathString());
        this.attributeValidators.computeIfAbsent(attribute, (key) -> new TreeSet<>()).add(validator);
        this.attributeValidatorFields.computeIfAbsent(attribute, (key) -> new LinkedHashMap<>()).put(validator, field);
    }

    /**
     * Returns {@code true} if the set of validators contains a {@link CoupledValidator} that is not the input validator.
     * @param validators validators
     * @param validator validator that is about to be added
     * @return {@code true} if the set of validators contains a {@link CoupledValidator}
     */
    private boolean coupledValidatorExists(final Set<ValueValidator> validators, final ValueValidator validator)
    {
        return validators != null
                && validators.stream().filter((v) -> v instanceof CoupledValidator && !v.equals(validator)).count() > 0;
    }

    /**
     * Returns a message why the node is invalid, empty if it is valid. This only concerns validators on node level, i.e. not on
     * attribute or value level. E.g. because the node is duplicate in its parent.
     * @return message why the id is invalid, empty if it is valid.
     */
    public Optional<String> reportInvalidNode()
    {
        if (this.nodeValid == null)
        {
            for (Function<XsdTreeNode, String> validator : this.nodeValidators)
            {
                String message = validator.apply(this);
                if (message != null)
                {
                    this.nodeInvalidMessage = message;
                    this.nodeValid = false;
                    return Optional.of(message);
                }
            }
            this.nodeValid = true;
        }
        return Optional.ofNullable(this.nodeInvalidMessage);
    }

    /**
     * Returns a message why the id is invalid, empty if it is valid.
     * @return message why the id is invalid, empty if it is valid.
     */
    public Optional<String> reportInvalidId()
    {
        if (!isActive())
        {
            return Optional.empty();
        }
        return isIdentifiable() ? reportInvalidAttributeValue(getAttributeIndexByName("Id")) : Optional.empty();
    }

    /**
     * Returns a message why the value is invalid, empty if it is valid.
     * @return message why the value is invalid, empty if it is valid.
     */
    public Optional<String> reportInvalidValue()
    {
        if (this.valueValid == null)
        {
            if (!isEditable() || !isActive())
            {
                this.valueInvalidMessage = null;
                this.valueValid = true;
                return Optional.empty();
            }

            Supplier<String> getter = () -> getValueOrDefault();
            Consumer<String> setter = v -> this.value = v;
            Supplier<Optional<ExpressionAdapter<?, ?>>> adapterSupplier = () -> AdapterRegistry.getElementAdapter(getNodeName(),
                    getRelevantNode(), (n) -> this.schema.getType(n).orElse(null));
            Supplier<Optional<String>> valeuValidationSupplier =
                    () -> ValueValidator.reportInvalidValue(this.xsdNode, getValueOrDefault(), this.schema);
            Optional<String> message = ValueValidator.reportInvalidWithExpression(this, valueIsExpression(), getter, setter,
                    adapterSupplier, this.valueValidators.navigableKeySet(), valeuValidationSupplier);

            this.valueInvalidMessage = message.orElse(null);
            this.valueValid = message.isEmpty();
        }
        return Optional.ofNullable(this.valueInvalidMessage);
    }

    /**
     * Returns a message why the attribute value is invalid, empty if it is valid.
     * @param index index of the attribute.
     * @return message why the attribute value is invalid, empty if it is valid.
     * @throws IndexOutOfBoundsException when the index is not in the bounds for the number of attributes
     */
    public Optional<String> reportInvalidAttributeValue(final int index)
    {
        Objects.checkIndex(index, attributeCount());
        if (this.attributeValid.get(index) == null)
        {
            if (!isActive())
            {
                this.attributeInvalidMessage.set(index, null);
                this.attributeValid.set(index, true);
                return Optional.empty();
            }
            if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
            {
                XsdTreeNode root = getPath().get(0);
                if (root instanceof XsdTreeNodeRoot)
                {
                    Optional<String> message = ValueValidator.reportInvalidInclude(((XsdTreeNodeRoot) root).getBaseUri(),
                            this.attributeValues.get(0), this.attributeValues.get(1));
                    this.attributeInvalidMessage.set(index, message.orElse(null));
                    this.attributeValid.set(index, message.isEmpty());
                    return message;
                }
                else
                {
                    // node is being deleted and has no parent anymore
                    this.attributeInvalidMessage.set(index, null);
                    this.attributeValid.set(index, true);
                    return Optional.empty();
                }
            }

            Supplier<String> getter = () -> getAttributeValueOrDefault(index);
            Consumer<String> setter = v -> this.attributeValues.set(index, v);
            Supplier<Optional<ExpressionAdapter<?, ?>>> adapterSupplier =
                    () -> AdapterRegistry.getAttributeAdapter(getNodeName(), getRelevantNode(), getAttributeNode(index),
                            (n) -> this.schema.getType(n).orElse(null));
            SortedSet<ValueValidator> validatorSet =
                    this.attributeValidators.computeIfAbsent(getAttributeNameByIndex(index), key -> new TreeSet<>());
            Supplier<Optional<String>> valueValidationSupplier = () -> ValueValidator
                    .reportInvalidAttributeValue(getAttributeNode(index), getAttributeValueOrDefault(index), this.schema);
            Optional<String> message = ValueValidator.reportInvalidWithExpression(this, attributeIsExpression(index), getter,
                    setter, adapterSupplier, validatorSet, valueValidationSupplier);

            this.attributeInvalidMessage.set(index, message.orElse(null));
            this.attributeValid.set(index, message.isEmpty());
            return message;
        }
        return Optional.ofNullable(this.attributeInvalidMessage.get(index));
    }

    // ====== Save / load ======

    /**
     * Saves the content of this node in a new XML element under the given XML parent. This involves a value, attributes, and
     * children. Children are further saved in a recursive manner. If this node is not active, this method does nothing.<br>
     * <br>
     * If this node represents a sequence as a choice option, all children are saved directly under the given XML parent node,
     * and no information of this node itself is saved (as such nodes have no attributes or value). In other words, in that case
     * this node is only a virtual layer presented to the user, but does not result in a layer in XML.
     * @param document used to create the new XML node.
     * @param xmlParent parent XML node.
     */
    public void saveXmlNodes(final Document document, final Node xmlParent)
    {
        if (!this.active)
        {
            return;
        }

        // xi:include
        if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
        {
            Element element = document.createElement(getNodeName());
            xmlParent.appendChild(element);
            if (this.attributeValues != null && this.attributeValues.get(0) != null)
            {
                element.setAttribute("href", this.attributeValues.get(0));
                if (this.attributeValues.get(1) != null)
                {
                    Element fallback = document.createElement("xi:fallback");
                    element.appendChild(fallback);
                    Element include = document.createElement("xi:include");
                    fallback.appendChild(include);
                    include.setAttribute("href", this.attributeValues.get(1));
                }
            }
            return;
        }

        // sequences do not add a level in the xml, forward directly under parent
        if (this.xsdNode.getNodeName().equals("xsd:sequence"))
        {
            for (int index = 0; index < this.getChildCount(); index++)
            {
                this.children.get(index).saveXmlNodes(document, xmlParent);
            }
            return;
        }

        Element element = document.createElement("ots:" + getNodeName());
        xmlParent.appendChild(element);

        if (this.value != null && !this.value.isEmpty())
        {
            element.setTextContent(this.value);
        }

        for (int index = 0; index < attributeCount(); index++)
        {
            String attributeValue = this.attributeValues.get(index);
            if (attributeValue != null && !attributeValue.isEmpty())
            {
                element.setAttribute(getAttributeNameByIndex(index), attributeValue);
            }
        }

        for (int index = 0; index < this.getChildCount(); index++)
        {
            if (!this.children.get(index).isIncluded)
            {
                this.children.get(index).saveXmlNodes(document, element);
            }
        }
    }

    /**
     * Parses the information from an XML node into this node. This entails a tag value, attributes, and children, for as far as
     * each of these is present. In a recursive manner, all child nodes are further loaded.
     * @param nodeXml node from XML.
     */
    public void loadXmlNodes(final Node nodeXml)
    {
        getRoot().getWorker().progress();
        setActive();

        if (this.xsdNode.equals(XiIncludeNode.XI_INCLUDE))
        {
            assureAttributesAndDescription();
            setAttributeValue(0, DocumentReader.getAttribute(nodeXml, "href").orElse(null));
            Optional<Node> fallback = DocumentReader.getChild(nodeXml, "xi:fallback");
            if (fallback.isPresent())
            {
                Optional<Node> fallbackInclude = DocumentReader.getChild(fallback.get(), "xi:include");
                if (fallbackInclude.isPresent())
                {
                    setAttributeValue(1, DocumentReader.getAttribute(fallbackInclude.get(), "href").orElse(null));
                }
            }
            return;
        }

        // value
        String candidateValue = "";
        if (nodeXml.getChildNodes() != null)
        {
            if (isType("ots:MultiLineString"))
            {
                candidateValue = nodeXml.getTextContent();
                if (candidateValue == null)
                {
                    candidateValue = "";
                }
            }
            else
            {
                NodeList childs = nodeXml.getChildNodes();
                for (int indexXml = 0; indexXml < childs.getLength(); indexXml++)
                {
                    Node child = childs.item(indexXml);
                    if (child.getNodeName().equals("#text"))
                    {
                        String nodeValue = child.getNodeValue();
                        if (!nodeValue.isBlank())
                        {
                            candidateValue += nodeValue;
                        }
                    }
                }
            }
        }
        if (!candidateValue.isEmpty())
        {
            String previous = this.value;
            this.value = candidateValue;
            fireEvent(new Event(VALUE_CHANGED, new Object[] {this, previous}));
        }

        // attributes
        assureAttributesAndDescription();
        if (nodeXml.getAttributes() != null)
        {
            for (int index = 0; index < nodeXml.getAttributes().getLength(); index++)
            {
                Node attributeNode = nodeXml.getAttributes().item(index);
                switch (attributeNode.getNodeName())
                {
                    case "xmlns:ots":
                    case "xmlns:xi":
                    case "xmlns:xsi":
                    case "xsi:schemaLocation":
                        continue;
                    default:
                        try
                        {
                            setAttributeValue(attributeNode.getNodeName(), attributeNode.getNodeValue());
                        }
                        catch (NoSuchElementException e)
                        {
                            Logger.ots().warn("Unable to load attribute {}=\"{}\" in {}.", attributeNode.getNodeName(),
                                    attributeNode.getNodeValue(), getShortString());
                        }
                }
            }
        }

        // children
        assureChildren();
        if (nodeXml.getChildNodes() != null)
        {
            loadChildren(new LoadingIndices(0, 0), nodeXml.getChildNodes(), false);
            // In included nodes, remove nodes that will not contain any of the loaded xml data. For example remove nodes that
            // are otherwise shown as inactive and allow a user to enable it, which makes no sense for imported nodes.
            if (this.isIncluded)
            {
                int index = 0;
                while (index < this.children.size())
                {
                    boolean relevantForAny = false;
                    for (int indexXml = 0; indexXml < nodeXml.getChildNodes().getLength(); indexXml++)
                    {
                        String xmlName = Schema.stripOts(nodeXml.getChildNodes().item(indexXml).getNodeName());
                        if (this.children.get(index).isRelevantNode(xmlName))
                        {
                            relevantForAny = true;
                            break;
                        }
                    }
                    if (!relevantForAny)
                    {
                        // can't do a remove() on the node, as it might just become deactivated and still be visible
                        XsdTreeNode child = this.children.remove(index);
                        getRoot().fireEvent(XsdTreeNodeRoot.NODE_REMOVED, new Object[] {child, this, index});
                        child.parent = null;
                    }
                    else
                    {
                        index++;
                    }
                }
            }

        }
        invalidate();
    }

    /**
     * Parses child nodes from XML in to this node's children, as far as it can given available inactive child nodes. Note that
     * these child nodes are derived from the XSD schema. This method will first find a relevant node to load each child XML
     * node into. The relevant node can be found in two ways:
     * <ol>
     * <li>The previous child node is relevant for the XML child node. This happens when XML specifies multiple nodes of the
     * same type, in a sequence or choice with multiple occurrence. The previous child node will be added, such that information
     * of the XML child node can be loaded in to the added child node.</li>
     * <li>We move to the next child node until we find a node that is relevant for the XML child node. This should only skip
     * inactive nodes for which XML specifies no information.</li>
     * </ol>
     * Next, the information from XML is loaded in to the relevant child node. This can happen in four ways:
     * <ol>
     * <li>The relevant node is not a choice or sequence, information is loaded in to it with {@link #loadXmlNodes}.</li>
     * <li>The relevant node is a sequence. The relevant child in the sequence is found, and all XML child nodes that can be
     * loaded in to it, are by calling {@link #loadChildren}.</li>
     * <li>The relevant node is a choice, where the relevant option is not a sequence. The option will be set in the choice.
     * Information is loaded in to the selected option with {@link #loadXmlNodes}.</li>
     * <li>The relevant node is a choice, where the relevant option is a sequence. The option (sequence node) will be set in the
     * choice. The relevant child in the sequence is found, and all XML child nodes that can be loaded in to it, are by calling
     * {@link #loadChildren}.</li>
     * </ol>
     * Note that for case 3, the child content of a deeper {@link XsdTreeNode} is defined at the same level in XML. Hence, only
     * some of the XML children may be loaded in the deeper level. To keep track of which XML child nodes are loaded where, the
     * value {@link LoadingIndices#getXmlNode()} is given as input (previous nodes have already been loaded at a higher level or
     * in another choice sequence). In this value also the index of the first XML child node that could not be loaded in the
     * choice sequence is returned.<br>
     * <br>
     * The parameter {@link LoadingIndices} is also used when an XML node cannot be loaded at all because it does not comply
     * with the XSD schema. This will cause the loading to run through all children to see whether it can be loaded there. The
     * second value {@link LoadingIndices#getXsdTreeNode()} is used as input to know where to continue in a second call to this
     * method after an earlier call came across an XML node that could not be loaded. In {@link LoadingIndices#getXsdTreeNode()}
     * the index of the last child node in to which XML data was loaded is given.
     * @param indices index of the first XML child node to load, and first {@link XsdTreeNode} index to use.
     * @param childrenXml list of XML child nodes as specified within one parent XML tag.
     * @param loadingSubSequence whether this call is loading children as a sub-sequence.
     */
    protected void loadChildren(final LoadingIndices indices, final NodeList childrenXml, final boolean loadingSubSequence)
    {
        List<XsdTreeNode> loadedChildren = new ArrayList<>(); // to skip nodes in later passes
        int passes = 0;
        int maxPasses = 1;
        int loadedDuringPass = 0;
        Optional<Node> complexType = DocumentReader.getChild(this.xsdNode, "xsd:complexType");
        if (complexType.isPresent())
        {
            Optional<Node> sequence = DocumentReader.getChild(complexType.get(), "xsd:sequence");
            if (sequence.isPresent())
            {
                int max = Occurs.MAX.get(sequence.get());
                maxPasses = max == -1 ? Integer.MAX_VALUE : max;
            }
        }

        int xmlNodeIndex = indices.getXmlNode();
        int xsdTreeNodeIndex = indices.getXsdTreeNode();
        while (xmlNodeIndex < childrenXml.getLength())
        {
            Node childNodeXml = childrenXml.item(xmlNodeIndex);
            if (childNodeXml.getNodeName().equals("#text"))
            {
                xmlNodeIndex++;
                continue;
            }

            // find relevant node: previous node, or skip to next until we find the relevant node
            String nameXml = Schema.stripOts(childNodeXml.getNodeName());
            if (xsdTreeNodeIndex > 0 && this.children.get(xsdTreeNodeIndex - 1).isRelevantNode(nameXml))
            {
                if (xsdTreeNodeIndex >= this.children.size() || !this.children.get(xsdTreeNodeIndex).isRelevantNode(nameXml))
                {
                    this.children.get(xsdTreeNodeIndex - 1).add();
                }
            }
            else
            {
                while (xsdTreeNodeIndex < this.children.size() && (!this.children.get(xsdTreeNodeIndex).isRelevantNode(nameXml)
                        || loadedChildren.contains(this.children.get(xsdTreeNodeIndex))))
                {
                    xsdTreeNodeIndex++;
                }
                if (xsdTreeNodeIndex >= this.children.size())
                {
                    if (loadedDuringPass == 0)
                    {
                        Logger.ots().warn("Failing to load {}, it is not a valid node.", nameXml);
                        xmlNodeIndex++;
                        xsdTreeNodeIndex = 0; // start next pass, without increasing # passes as to just skip the node
                        continue;
                    }
                    else
                    {
                        passes++;
                        if (passes >= maxPasses)
                        {
                            if (!loadingSubSequence) // when loading sub sequence, just escalate back the recursion
                            {
                                Logger.ots().warn("Failing to load {}, maximum number of passes reached.", nameXml);
                            }
                            indices.setXmlNode(xmlNodeIndex);
                            return;
                        }
                    }
                    xsdTreeNodeIndex = 0; // start next pass
                    loadedDuringPass = 0;
                    continue;
                }
            }

            // load information in relevant node, can be a choice, can be a sequence in a choice
            XsdTreeNode relevantChild = this.children.get(xsdTreeNodeIndex);
            if (relevantChild.choice == null)
            {
                if (relevantChild.getNodeName().equals("xsd:sequence"))
                {
                    LoadingIndices sequenceIndices = new LoadingIndices(xmlNodeIndex, 0);
                    relevantChild.loadChildren(sequenceIndices, childrenXml, true); // recursion for sequence
                    loadedChildren.add(relevantChild);
                    xmlNodeIndex = sequenceIndices.getXmlNode() - 1; // continue from first not loaded (if any)
                }
                else
                {
                    relevantChild.loadXmlNodes(childNodeXml); // recursion for regular node
                    loadedChildren.add(relevantChild);
                }
            }
            else
            {
                boolean optionSet = false;
                for (XsdTreeNode option : relevantChild.choice.options)
                {
                    if (option.xsdNode.getNodeName().equals("xsd:sequence"))
                    {
                        for (XsdTreeNode child : option.children)
                        {
                            if (child.isRelevantNode(nameXml))
                            {
                                relevantChild.choice.setOption(option);
                                LoadingIndices optionIndices = new LoadingIndices(xmlNodeIndex, 0);
                                option.loadChildren(optionIndices, childrenXml, true); // recursion for option sequence
                                loadedChildren.add(option);
                                xmlNodeIndex = optionIndices.getXmlNode() - 1; // continue from first not loaded (if any)
                                optionSet = true;
                                break;
                            }
                        }
                    }
                    if (option.getNodeName().equals(nameXml))
                    {
                        relevantChild.choice.setOption(option);
                        option.loadXmlNodes(childNodeXml); // recursion for regular option node
                        optionSet = true;
                    }
                    if (optionSet)
                    {
                        for (XsdTreeNode otherOption : relevantChild.choice.options)
                        {
                            if (!otherOption.equals(option))
                            {
                                otherOption.setActive();
                            }
                        }
                        break;
                    }
                }
            }
            loadedDuringPass++;
            xsdTreeNodeIndex++;
            indices.setXsdTreeNode(xsdTreeNodeIndex);
            xmlNodeIndex++;
        }
        indices.setXmlNode(xmlNodeIndex);
    }

    /**
     * Checks whether this node is relevant to contain the information of the given tag name from XML. Being relevant means any
     * of the following:
     * <ol>
     * <li>The name of this node is equal to the tag, and thus directly contains the tag information.</li>
     * <li>This node is a sequence that has a child element that is considered relevant (in a recursive manner).</li>
     * <li>This node is a choice, and an option of this choice is considered relevant (in a recursive manner).</li>
     * <li>This node is a choice, and one of its options is a sequence that has a child element that is considered relevant (in
     * a recursive manner).</li>
     * </ol>
     * Given the recursive nature of 2, 3 and 4, in the end some node has a name equal to the tag from XML.
     * @param nameXml tag name from XML.
     * @return whether this node is relevant to contain the information of the given tag name from XML.
     */
    private boolean isRelevantNode(final String nameXml)
    {
        if (this.getNodeName().equals(nameXml))
        {
            return true;
        }
        if (this.choice == null)
        {
            if (getNodeName().equals("xsd:sequence"))
            {
                this.active = true;
                assureChildren();
                for (XsdTreeNode child : this.children)
                {
                    boolean relevant = child.isRelevantNode(nameXml);
                    if (relevant)
                    {
                        return relevant;
                    }
                }
            }
            return false;
        }
        if (this.equals(this.choice.selected))
        {
            for (XsdTreeNode option : this.choice.options)
            {
                if (option.xsdNode.getNodeName().equals("xsd:sequence"))
                {
                    option.active = true;
                    option.assureChildren();
                    for (XsdTreeNode child : option.children)
                    {
                        boolean relevant = child.isRelevantNode(nameXml);
                        if (relevant)
                        {
                            return relevant;
                        }
                    }
                }
                else if (!option.equals(this))
                {
                    boolean relevant = option.isRelevantNode(nameXml);
                    if (relevant)
                    {
                        return relevant;
                    }
                }
            }
        }
        return false;
    }

    // ====== Listeners ======

    @Override
    public boolean addListener(final EventListener listener, final EventType eventType, final ReferenceType referenceType)
    {
        boolean result = super.addListener(listener, eventType, referenceType);
        sortListeners(eventType);
        return result;
    }

    @Override
    public boolean addListener(final EventListener listener, final EventType eventType)
    {
        boolean result = super.addListener(listener, eventType);
        sortListeners(eventType);
        return result;
    }

    /**
     * Prioritizes listeners by: Undo, KeyValidator, KeyrefValidator, CoupledValidator, any other listener. This is to support
     * the flow of dependencies when nodes need to be validated to create couplings. For example the RoadLayoutElementValidator
     * depending on the coupling between Link.DefinedRoadLayout (node value) to a Definitions.RoadLayouts.RoadLayout (Id
     * attribute value). However, this does not create any guarantee as the flow of actions and cascading changes is more
     * complex than this linear notion. For example because an undo action creates several nodes in a single action.
     * @param eventType event type for which to sort the listeners.
     */
    private void sortListeners(final EventType eventType)
    {
        EventListenerMap map = getEventListenerMap();
        Reference<EventListener> undo = null;
        List<Reference<EventListener>> list = map.get(eventType);
        List<Reference<EventListener>> keys = new ArrayList<>();
        List<Reference<EventListener>> keyrefs = new ArrayList<>();
        List<Reference<EventListener>> coupled = new ArrayList<>();
        for (Reference<EventListener> listen : list)
        {
            if (listen.get() instanceof Undo)
            {
                undo = listen;
            }
            else if (listen.get() instanceof KeyValidator)
            {
                keys.add(listen);
            }
            else if (listen.get() instanceof KeyrefValidator)
            {
                keyrefs.add(listen);
            }
            else if (listen.get() instanceof CoupledValidator)
            {
                coupled.add(listen);
            }
        }
        list.removeAll(coupled);
        list.removeAll(keyrefs);
        list.removeAll(keys);
        list.addAll(0, coupled);
        list.addAll(0, keyrefs);
        list.addAll(0, keys);
        if (undo != null)
        {
            list.remove(undo);
            list.add(0, undo);
        }
    }

}
