package org.opentrafficsim.editor;

import java.net.URI;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import org.djutils.eval.Eval;
import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventListenerMap;
import org.djutils.event.EventProducer;
import org.djutils.event.EventType;
import org.djutils.event.reference.ReferenceType;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.editor.OtsEditor.Worker;
import org.opentrafficsim.editor.decoration.validation.KeyValidator;
import org.opentrafficsim.editor.decoration.validation.KeyrefValidator;
import org.opentrafficsim.editor.decoration.validation.XPathValidator;
import org.w3c.dom.Node;

/**
 * Extends {@code XsdTreeNode} with event producer capabilities. In this way there is a clear central point for subscription to
 * events on node creation and removal. Because this node itself is created, and the tree table model will expand two layers,
 * for none of those nodes creation events can be thrown regularly after listeners have had a change to register with this root
 * node. Therefore, this class overrides {@code addListener(...)} to throw a creation event for all existing nodes in the tree.
 * <br>
 * <br>
 * This class also sets up a listener for all xsd:key, xsd:keyref and xsd:unique from the schema.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class XsdTreeNodeRoot extends XsdTreeNode
{

    /** All event producer. */
    private final EventProducer allEventProducer = new EventProducer()
    {
        /** Listener map. */
        private final EventListenerMap map = new EventListenerMap();

        @Override
        public EventListenerMap getEventListenerMap()
        {
            return this.map;
        }
    };

    /**
     * Event when a node is created. This event is always thrown by the root of the data structure. Listeners should register
     * with the root.
     */
    public static final EventType NODE_CREATED = new EventType("NODECREATED",
            new MetaData("Node created", "Created tree node",
                    new ObjectDescriptor("Node created", "Created tree node", XsdTreeNode.class),
                    new ObjectDescriptor("Parent", "Parent node", XsdTreeNode.class),
                    new ObjectDescriptor("Index", "Index where it is in the parent", Integer.class)));

    /**
     * Event when a node is removed. Invoked for each individual node, including all child nodes of a node that a user removes.
     * This event is always thrown by the root of the data structure. Listeners should register with the root.
     */
    public static final EventType NODE_REMOVED = new EventType("NODEREMOVED",
            new MetaData("Node removed", "Removed tree node",
                    new ObjectDescriptor("Node removed", "Removed tree node", XsdTreeNode.class),
                    new ObjectDescriptor("Parent", "Parent node", XsdTreeNode.class),
                    new ObjectDescriptor("Index", "Index where it was in the parent", Integer.class)));

    /** Base URI used to resolve relative paths in include nodes. */
    private URI baseUri;

    /** Eval supplier. */
    private final Supplier<Eval> evalSupplier;

    /** Worker. */
    private final Worker worker;

    /**
     * Constructor for root node, based on a schema.
     * @param schema XSD Schema.
     * @param evalSupplier eval supplier
     * @param worker worker
     */
    public XsdTreeNodeRoot(final Schema schema, final Supplier<Eval> evalSupplier, final Worker worker)
    {
        super(schema);
        this.evalSupplier = evalSupplier;
        this.worker = worker;
        // pointless to fire NODE_CREATED event, no one can be listening yet
        setupXPathListener(schema);
    }

    /**
     * Notify all-node listeners of the event.
     * @param event event
     */
    protected void notifyAllNodesListeners(final Event event)
    {
        this.allEventProducer.fireEvent(event);
    }

    /**
     * Add a listener that receives events on any node in the tree.
     * @param listener listener
     * @param type event type
     */
    public void addAllNodesListener(final EventListener listener, final EventType type)
    {
        this.allEventProducer.addListener(listener, type);
    }

    /**
     * Remove a listener that receives events on any node in the tree.
     * @param listener listener
     * @param type event type
     */
    public void removeAllNodesListener(final EventListener listener, final EventType type)
    {
        this.allEventProducer.removeListener(listener, type);
    }

    /**
     * Returns the base URI.
     * @return base URI
     */
    public URI getBaseUri()
    {
        return this.baseUri;
    }

    /**
     * Set the base URI.
     * @param baseUri base URI
     */
    public void setBaseUri(final URI baseUri)
    {
        if (Objects.equals(this.baseUri, baseUri))
        {
            return;
        }
        this.baseUri = baseUri;
        // invalidate entire tree, as saving may trigger relative paths to includes to become ok, causing types to be found
        invalidateAll();
    }

    @Override
    public XsdTreeNodeRoot getRoot()
    {
        return this;
    }

    /**
     * Returns the evaluator.
     * @return evaluator
     */
    public Eval getEval()
    {
        return this.evalSupplier.get();
    }

    /**
     * Returns the worker for bulk work.
     * @return worker for bulk work
     */
    protected Worker getWorker()
    {
        return this.worker;
    }

    /**
     * {@inheritDoc} Overridden to throw events on existing nodes to the listener.
     */
    @Override
    public boolean addListener(final EventListener listener, final EventType eventType, final int position,
            final ReferenceType referenceType)
    {
        if (NODE_CREATED.equals(eventType))
        {
            try
            {
                XsdTreeNodeUtil.fireCreatedEventOnExistingNodes(this, listener);
            }
            catch (RemoteException exception)
            {
                throw new OtsRuntimeException("Unexpected remote exception in local context.", exception);
            }
        }
        return super.addListener(listener, eventType, position, referenceType);
    }

    /**
     * Sets up the listener that reports on new and removed nodes for each xsd:key, xsd:keyref and xsd:unique. It is up to each
     * key to determine whether the node is relevant for the key.
     * @param schema schema.
     */
    private void setupXPathListener(final Schema schema)
    {
        Set<KeyValidator> keys = new LinkedHashSet<>();
        for (Entry<String, Node> entry : schema.keys().entrySet())
        {
            String path = entry.getKey().substring(0, entry.getKey().lastIndexOf("."));
            keys.add(new KeyValidator(entry.getValue(), path, this.worker::bulkWork));
        }
        Set<KeyValidator> uniques = new LinkedHashSet<>();
        for (Entry<String, Node> entry : schema.uniques().entrySet())
        {
            String path = entry.getKey().substring(0, entry.getKey().lastIndexOf("."));
            uniques.add(new KeyValidator(entry.getValue(), path, this.worker::bulkWork));
        }
        Set<KeyrefValidator> keyrefs = new LinkedHashSet<>();
        for (Entry<String, Node> entry : schema.keyrefs().entrySet())
        {
            String keyName = Schema.stripOts(DocumentReader.getAttribute(entry.getValue(), "refer").get());
            for (KeyValidator key : keys)
            {
                if (key.getKeyName().equals(keyName))
                {
                    String path = entry.getKey().substring(0, entry.getKey().lastIndexOf("."));
                    keyrefs.add(new KeyrefValidator(entry.getValue(), path, key, this, this.worker::bulkWork));
                    break;
                }
            }
            for (KeyValidator unique : uniques)
            {
                if (unique.getKeyName().equals(keyName))
                {
                    String path = entry.getKey().substring(0, entry.getKey().lastIndexOf("."));
                    keyrefs.add(new KeyrefValidator(entry.getValue(), path, unique, this, this.worker::bulkWork));
                    break;
                }
            }
        }

        /*
         * A cache is created that stores a list of relevant listeners per path string. Whether a validator actually attaches to
         * a node
         */
        List<XPathValidator> all = new ArrayList<>(keys.size() + keyrefs.size() + uniques.size());
        all.addAll(keys);
        all.addAll(keyrefs);
        all.addAll(uniques);
        Map<String, List<XPathValidator>> relevantPerPath = new LinkedHashMap<>();

        EventListener listener = new EventListener()
        {
            @Override
            public void notify(final Event event)
            {
                XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
                List<XPathValidator> relevant = relevantPerPath.computeIfAbsent(node.getPathString(), (path) ->
                {
                    List<XPathValidator> list = new ArrayList<>();
                    for (XPathValidator validator : all)
                    {
                        if (validator.isRelevantPath(path))
                        {
                            list.add(validator);
                        }
                    }
                    return list;
                });
                boolean created = NODE_CREATED.equals(event.getType());
                for (XPathValidator validator : relevant)
                {
                    if (created)
                    {
                        validator.addNode(node);
                    }
                    else
                    {
                        validator.removeNode(node);
                    }
                }
            }
        };

        addListener(listener, NODE_CREATED);
        addListener(listener, NODE_REMOVED);
    }

}
