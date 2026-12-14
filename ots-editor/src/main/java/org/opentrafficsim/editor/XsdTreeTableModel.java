package org.opentrafficsim.editor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import javax.swing.tree.TreePath;

import org.djutils.eval.Eval;
import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.opentrafficsim.editor.OtsEditor.Worker;
import org.w3c.dom.Document;

import com.google.common.base.Objects;

import de.javagl.treetable.AbstractTreeTableModel;
import de.javagl.treetable.JTreeTable;
import de.javagl.treetable.TreeTableModel;

/**
 * Defines the columns in the {@code JTreeTable}. Most functionality is forwarded to the tree with {@code XsdTreeNode}'s.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class XsdTreeTableModel extends AbstractTreeTableModel implements EventListener
{

    /** Column names. */
    private static final String[] COLUMN_NAMES = new String[] {"Item", "Id", "Value", "#"};

    /** Index of the tree column. */
    public static final int TREE_COLUMN = Arrays.asList(COLUMN_NAMES).indexOf("Item");

    /** Index of the Id column. */
    public static final int ID_COLUMN = Arrays.asList(COLUMN_NAMES).indexOf("Id");

    /** Index of the Value column. */
    public static final int VALUE_COLUMN = Arrays.asList(COLUMN_NAMES).indexOf("Value");

    /** Minimum column widths. */
    private static final int[] MIN_COLUMN_WIDTHS = new int[] {100, 50, 50, 30};

    /** Preferred column widths. */
    private static final int[] PREFERRED_COLUMN_WIDTHS = new int[] {600, 200, 200, 30};

    /** Column classes. */
    private static final Class<?>[] COLUMN_CLASSES =
            new Class<?>[] {TreeTableModel.class, String.class, String.class, String.class};

    /** Tree table, so it can be repainted when a value or attribute has changed. */
    private JTreeTable treeTable;

    /** Node that is selected, or that should be selected when the tree table has processed pending changes. */
    private XsdTreeNode selectedNode;

    /** Whether the model is currently processing a data structure event. */
    private boolean updatingSelection;

    /** Whether the selection is currently being restored from the selected node. */
    private boolean restoringSelection;

    /** Root of the data structure. */
    private XsdTreeNodeRoot dataStructureRoot;

    /**
     * Nodes that have been inserted into the tree table model. This is used to prevent removal or replacement events for nodes
     * that are not visible in the tree, e.g. options of a choice that are not selected.
     */
    private final Set<XsdTreeNode> inserted = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Whether changes should be ignored, e.g. while loading a file. */
    private Supplier<Boolean> ignoreChanges;

    /**
     * Whether modal bulk work is in progress on another thread. While set, this model presents an empty tree to Swing,
     * suppresses all tree model events, and does not read or write any {@code XsdTreeNode}. Use {@link #startModalBulk()} and
     * {@link #endModalBulk()} rather than setting this field directly, as those also reset the state of the tree view.
     */
    private volatile boolean modalBulkWork;

    /** Whether filtering is enabled from the UI. */
    private final Supplier<Boolean> filterEnabled;

    /** Search text from the UI used to filter visible rows. */
    private final Supplier<String> filterText;

    /** Filter column. */
    private final Supplier<String> filterColumn;

    /** Last filter text supplied by the UI for which the normalized filter was determined. */
    private String filterTextSource;

    /** Normalized active filter text, or {@code null} if no filter is active. */
    private String normalizedFilter;

    /** Cache of node visibility for the current filter, to avoid repeated recursive scans and label construction. */
    private final Map<XsdTreeNode, Boolean> visibilityCache = new IdentityHashMap<>();

    /** Filter for which the visibility cache is valid. */
    private String visibilityFilter;

    /**
     * Constructor.
     * @param document XSD document.
     * @param evalSupplier eval supplier
     * @param filterEnabled whether row filtering is enabled
     * @param filterText search text supplier used for row filtering
     * @param filterColumn column to filter on
     * @param worker worker
     */
    protected XsdTreeTableModel(final Document document, final Supplier<Eval> evalSupplier,
            final Supplier<Boolean> filterEnabled, final Supplier<String> filterText, final Supplier<String> filterColumn,
            final Worker worker)
    {
        super(null);
        this.filterEnabled = filterEnabled;
        this.filterText = filterText;
        this.filterColumn = filterColumn;
        reinitialize(document, evalSupplier, worker);
    }

    /**
     * Reinitializes this model with a new data structure root. This allows a single model (and thus a single JTreeTable) to be
     * reused when a new schema/file is loaded. Existing listeners on the previous root are removed.
     * @param document XSD document, may be {@code null} to clear the model
     * @param evalSupplier eval supplier
     * @param worker worker
     */
    public void reinitialize(final Document document, final Supplier<Eval> evalSupplier, final Worker worker)
    {
        if (this.dataStructureRoot != null)
        {
            this.dataStructureRoot.removeAllNodesListener(this, XsdTreeNodeRoot.NODE_CREATED);
            this.dataStructureRoot.removeAllNodesListener(this, XsdTreeNodeRoot.NODE_REMOVED);
            this.dataStructureRoot.removeAllNodesListener(this, XsdTreeNode.VALUE_CHANGED);
            this.dataStructureRoot.removeAllNodesListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
            this.dataStructureRoot.removeAllNodesListener(this, XsdTreeNode.OPTION_CHANGED);
            this.dataStructureRoot.removeAllNodesListener(this, XsdTreeNode.ACTIVATION_CHANGED);
            this.dataStructureRoot.removeAllNodesListener(this, XsdTreeNode.MOVED);
        }
        this.ignoreChanges = worker::bulkWork;
        this.dataStructureRoot = document == null ? null : new XsdTreeNodeRoot(new Schema(document), evalSupplier, worker);
        this.root = this.dataStructureRoot;
        this.selectedNode = null;
        this.updatingSelection = false;
        this.restoringSelection = false;
        this.inserted.clear();
        this.visibilityCache.clear();
        this.visibilityFilter = null;
        this.filterTextSource = null;
        this.normalizedFilter = null;
        if (this.dataStructureRoot != null)
        {
            this.dataStructureRoot.addAllNodesListener(this, XsdTreeNodeRoot.NODE_CREATED);
            this.dataStructureRoot.addAllNodesListener(this, XsdTreeNodeRoot.NODE_REMOVED);
            this.dataStructureRoot.addAllNodesListener(this, XsdTreeNode.VALUE_CHANGED);
            this.dataStructureRoot.addAllNodesListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
            this.dataStructureRoot.addAllNodesListener(this, XsdTreeNode.OPTION_CHANGED);
            this.dataStructureRoot.addAllNodesListener(this, XsdTreeNode.ACTIVATION_CHANGED);
            this.dataStructureRoot.addAllNodesListener(this, XsdTreeNode.MOVED);
            markInserted(this.dataStructureRoot);
        }
        fireTreeStructureChanged(this, new Object[] {this.root}, null, null);
    }

    /**
     * Changes the root of the tree table model (not of the data structure as such).
     * @param root new root, may be {@code null} to show the complete data structure
     */
    public void setRoot(final XsdTreeNode root)
    {
        XsdTreeNode potentialRoot = root == null ? this.dataStructureRoot : root;
        if (!Objects.equal(potentialRoot, this.root))
        {
            this.visibilityCache.clear();
            this.visibilityFilter = null;
            this.root = potentialRoot;
            this.inserted.clear();
            markInserted((XsdTreeNode) this.root);
            fireTreeStructureChangedIfNotModalBulk(this, new Object[] {this.root}, null, null);
        }
    }

    /**
     * Sets the tree table. This is used to repaint the tree table when a node value or attribute changes, and to track the
     * selected node so the selection can be restored when the tree table processes changes in the tree structure.
     * @param treeTable tree table.
     */
    public void setTreeTable(final JTreeTable treeTable)
    {
        this.treeTable = treeTable;
        if (treeTable != null)
        {
            TreePath path = treeTable.getTree().getSelectionPath();
            this.selectedNode = path == null ? null : (XsdTreeNode) path.getLastPathComponent();
            treeTable.getTree().addTreeSelectionListener((event) ->
            {
                if (!this.updatingSelection && !this.restoringSelection)
                {
                    TreePath selectionPath = treeTable.getTree().getSelectionPath();
                    if (selectionPath != null)
                    {
                        this.selectedNode = (XsdTreeNode) selectionPath.getLastPathComponent();
                    }
                }
            });
        }
    }

    /**
     * Returns the root of the data structure, rather than of the tree table view.
     * @return the root of the data structure, rather than of the tree table view
     */
    public XsdTreeNodeRoot getDataRoot()
    {
        return this.dataStructureRoot;
    }

    /**
     * Refreshes the entire tree table. This can be used after bulk changes to the data structure, such as loading a file, where
     * the individual events would result in many redundant updates. This also rebuilds the administration of nodes that are
     * currently visible.
     */
    public void refresh()
    {
        if (this.modalBulkWork)
        {
            return; // the tree is shown empty; endModalBulk() refreshes
        }
        this.visibilityCache.clear();
        this.visibilityFilter = null;
        this.inserted.clear();
        if (this.root != null)
        {
            markInserted((XsdTreeNode) this.root);
        }
        if (this.root != null)
        {
            fireTreeStructureChangedIfNotModalBulk(this, new Object[] {this.root}, null, null);
        }
    }

    /**
     * Starts modal bulk work, during which the data structure is modified on another thread. This must be called on the event
     * dispatch thread, before the data structure is touched. From here until {@link #endModalBulk()}, the model presents an
     * empty tree to Swing, so that paints triggered by e.g. a modal dialog never reach nodes that are being modified. All tree
     * model events are suppressed, and node events from the data structure are ignored.
     */
    public void startModalBulk()
    {
        if (this.modalBulkWork)
        {
            return;
        }
        this.modalBulkWork = true; // from here getRoot() returns null
        if (this.root != null)
        {
            // Make the tree view drop its layout cache, which holds the nodes that are about to change. This bypasses the
            // event suppression, and rebuilds the view from the (now empty) model.
            fireTreeStructureChanged(this, new Object[] {this.root}, null, null);
        }
    }

    /**
     * Ends bulk work. This must be called on the event dispatch thread, after the data structure is no longer modified by other
     * threads. The tree view is rebuilt from the loaded data structure. The selected node is selected again if it is still in
     * the tree.
     */
    public void endModalBulk()
    {
        if (!this.modalBulkWork)
        {
            return;
        }
        this.modalBulkWork = false;
        refresh();
        // the view needs to catch up with the refresh (and with expansion, see the editor) before a selection can be restored
        EdtQueue.invokeLater(this::restoreSelection);
    }

    @Override
    public Object getRoot()
    {
        return this.modalBulkWork ? null : super.getRoot();
    }

    /**
     * Fire {@link #fireTreeNodesInserted} if {@link #modalBulkWork bulkWork=false}.
     * @param source The source of the event
     * @param path The tree path
     * @param childIndices The child indices
     * @param children The children
     */
    private void fireTreeNodesInsertedIfNotModalBulk(final Object source, final Object[] path, final int[] childIndices,
            final Object[] children)
    {
        if (!this.modalBulkWork)
        {
            fireTreeNodesInserted(source, path, childIndices, children);
        }
    }

    /**
     * Fire {@link #fireTreeNodesRemoved} if {@link #modalBulkWork bulkWork=false}.
     * @param source The source of the event
     * @param path The tree path
     * @param childIndices The child indices
     * @param children The children
     */
    private void fireTreeNodesRemovedIfNotModalBulk(final Object source, final Object[] path, final int[] childIndices,
            final Object[] children)
    {
        if (!this.modalBulkWork)
        {
            fireTreeNodesRemoved(source, path, childIndices, children);
        }
    }

    /**
     * Fire {@link #fireTreeStructureChanged} if {@link #modalBulkWork bulkWork=false}.
     * @param source The source of the event
     * @param path The tree path
     * @param childIndices The child indices
     * @param children The children
     */
    private void fireTreeStructureChangedIfNotModalBulk(final Object source, final Object[] path, final int[] childIndices,
            final Object[] children)
    {
        if (!this.modalBulkWork)
        {
            fireTreeStructureChanged(source, path, childIndices, children);
        }
    }

    @Override
    public void notify(final Event event)
    {
        if (this.modalBulkWork)
        {
            return; // may be called from the bulk work thread; nothing here may touch nodes or Swing
        }
        if (this.ignoreChanges.get())
        {
            return; // bulk changes, e.g. loading a file, are followed by a refresh
        }
        this.visibilityCache.clear();
        this.visibilityFilter = null;
        this.updatingSelection = true;
        boolean structuralEvent = true;
        try
        {
            Object[] content = (Object[]) event.getContent();
            if (event.getType().equals(XsdTreeNodeRoot.NODE_CREATED))
            {
                nodeCreated((XsdTreeNode) content[0]);
            }
            else if (event.getType().equals(XsdTreeNodeRoot.NODE_REMOVED))
            {
                nodeRemoved((XsdTreeNode) content[0], (XsdTreeNode) content[1], (Integer) content[2]);
            }
            else if (event.getType().equals(XsdTreeNode.VALUE_CHANGED) || event.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED))
            {
                structuralEvent = nodeChanged((XsdTreeNode) content[0]);
            }
            else if (event.getType().equals(XsdTreeNode.OPTION_CHANGED))
            {
                optionChanged((XsdTreeNode) content[0], (XsdTreeNode) content[1], (XsdTreeNode) content[2]);
            }
            else if (event.getType().equals(XsdTreeNode.ACTIVATION_CHANGED))
            {
                activationChanged((XsdTreeNode) content[0]);
            }
            else if (event.getType().equals(XsdTreeNode.MOVED))
            {
                nodeMoved((XsdTreeNode) content[0], (Integer) content[1], (Integer) content[2]);
            }
        }
        finally
        {
            this.updatingSelection = false;
        }
        if (structuralEvent)
        {
            // The tree table defers its table data change, and clears its selection when processing it. Restore the selection
            // only after a structural change by the above events.
            EdtQueue.invokeLater(this::restoreSelection);
        }
    }

    /**
     * Handles a created node. Nodes that are not (yet) part of the visible tree, such as options of a choice that are not
     * selected, are ignored.
     * @param node created node
     */
    private void nodeCreated(final XsdTreeNode node)
    {
        XsdTreeNode parent = node.getParent();
        if (parent == null || !parent.isActive() || !isInTreeStructure(parent))
        {
            return; // root, or parent is not visible
        }
        Object[] path = pathTo(parent);
        if (path == null)
        {
            return;
        }
        int index = visibleChildren(parent).indexOf(node);
        if (index < 0)
        {
            return; // node is not part of the visible tree (yet)
        }
        markInserted(node);
        try
        {
            fireTreeNodesInsertedIfNotModalBulk(this, path, new int[] {index}, new Object[] {node});
        }
        catch (IndexOutOfBoundsException ex)
        {
            // fallback; we do not want the GUI to hang over this -- there is a hole somewhere in the registration
            fireTreeStructureChangedIfNotModalBulk(this, path, null, null);
        }
    }

    /**
     * Returns whether the node is part of the tree structure. A choice node is only part of it as a placeholder (no option
     * selected), and an option only when it is the selected option. Anything else is not shown, and neither are its children.
     * @param node node
     * @return whether the node is part of the tree structure
     */
    private static boolean isInTreeStructure(final XsdTreeNode node)
    {
        if (node.choice == null)
        {
            return true;
        }
        XsdTreeNode selected = node.choice.selected;
        return node.equals(selected == null ? node.choice : selected);
    }

    /**
     * Handles a removed node.
     * @param node removed node
     * @param parent parent of the removed node
     * @param index index at which the node was located in the parent
     */
    private void nodeRemoved(final XsdTreeNode node, final XsdTreeNode parent, final int index)
    {
        if (parent == null || !parent.isActive() || index < 0)
        {
            return;
        }
        if (node.equals(this.root))
        {
            setRoot(null);
        }
        Object[] path = pathTo(parent);
        if (path == null || !this.inserted.remove(node))
        {
            return;
        }
        if (isDescendantOrSelf(node, this.selectedNode))
        {
            List<XsdTreeNode> siblings = visibleChildren(parent);
            this.selectedNode = siblings.isEmpty() ? parent : siblings.get(Math.min(index, siblings.size() - 1));
        }
        try
        {
            fireTreeNodesRemovedIfNotModalBulk(this, path, new int[] {index}, new Object[] {node});
        }
        catch (IndexOutOfBoundsException ex)
        {
            // fallback; we do not want the GUI to hang over this -- there is a hole somewhere in the registration
            fireTreeStructureChangedIfNotModalBulk(this, path, null, null);
        }
    }

    /**
     * Handles a change of a node value or attribute. The tree table is repainted directly, rather than firing a tree model
     * event. The {@code TreeTableModelAdapter} translates any tree model event into a full table data change, and
     * {@code JTable} clears its selection on such an event. That would deselect the row after the first keystroke while
     * editing. A value or attribute change does not alter the tree structure, so a repaint is sufficient and keeps the
     * selection and the cell editor intact.
     * @param node changed node
     * @return whether a structural event was fired
     */
    private boolean nodeChanged(final XsdTreeNode node)
    {
        if (isFilterActive())
        {
            refresh();
            return true;
        }
        if (this.treeTable != null && pathTo(node) != null)
        {
            node.invalidate();
            this.treeTable.repaint();
        }
        return false;
    }

    /**
     * Handles a change of the selected option of a choice. The event is fired for every option, so only the event of the newly
     * selected option is used; events for cleared selections, and for options that are not selected, are ignored. Changes on
     * nodes that are not part of the visible tree, e.g. because another node is the root of the tree table model, are also
     * ignored, as no tree event can be fired for them.
     * @param option option on which the event was fired
     * @param selected newly selected option, or {@code null} when the selection was cleared
     * @param previous previously selected option
     */
    private void optionChanged(final XsdTreeNode option, final XsdTreeNode selected, final XsdTreeNode previous)
    {
        if (previous == selected)
        {
            return; // no structural change, e.g. an event used to trigger a listener
        }
        if (selected == null)
        {
            // A cleared selection does not change the structure of the visible tree, so there is nothing to fire.
            return;
        }
        if (selected.choice == selected)
        {
            // The selection reverted to the choice node itself, which represents that no option is selected. This occurs
            // when, for example, an add is undone. The choice node is either an already shown placeholder, or a temporary
            // wrapper that is removed by the undo of its creation event. The previously selected option is removed from
            // the view, at the index that the choice node has taken over in the parent.
            XsdTreeNode parent = selected.getParent();
            if (parent == null || !parent.isActive())
            {
                this.inserted.remove(previous);
                return;
            }
            Object[] parentPath = pathTo(parent);
            if (parentPath == null)
            {
                this.inserted.remove(previous);
                return;
            }
            if (isDescendantOrSelf(previous, this.selectedNode))
            {
                this.selectedNode = parent;
            }
            if (previous != null && this.inserted.remove(previous))
            {
                int index = visibleChildren(parent).indexOf(selected);
                try
                {
                    if (index >= 0)
                    {
                        fireTreeNodesRemovedIfNotModalBulk(this, parentPath, new int[] {index}, new Object[] {previous});
                    }
                    else
                    {
                        fireTreeStructureChangedIfNotModalBulk(this, parentPath, null, null);
                    }
                }
                catch (IndexOutOfBoundsException ex)
                {
                    fireTreeStructureChangedIfNotModalBulk(this, parentPath, null, null);
                }
            }
            return;
        }
        if (option != selected)
        {
            return;
        }
        XsdTreeNode parent = selected.getParent();
        if (parent == null || !parent.isActive())
        {
            return; // parent is not visible in the current tree
        }
        Object[] path = pathTo(parent);
        if (path == null)
        {
            // The parent is not part of the visible tree, e.g. because another node is the root of the tree table model;
            // firing an event would apply an index of a hidden parent to the current tree root.
            return;
        }
        int index = visibleChildren(parent).indexOf(selected);
        if (index < 0)
        {
            return;
        }
        if (isDescendantOrSelf(previous, this.selectedNode))
        {
            this.selectedNode = equivalentNode(previous, selected, this.selectedNode);
        }
        boolean removedPrevious = previous != null && this.inserted.remove(previous);
        try
        {
            if (removedPrevious)
            {
                fireTreeNodesRemovedIfNotModalBulk(this, path, new int[] {index}, new Object[] {previous});
            }
            if (removedPrevious || !this.inserted.contains(selected))
            {
                markInserted(selected);
                fireTreeNodesInsertedIfNotModalBulk(this, path, new int[] {index}, new Object[] {selected});
            }
        }
        catch (IndexOutOfBoundsException ex)
        {
            // fallback; we do not want the GUI to hang over this -- there is a hole somewhere in the registration
            fireTreeStructureChangedIfNotModalBulk(this, path, null, null);
        }
    }

    /**
     * Handles a change of the activation state of a node. The children of the node are added or removed, which is a change of
     * the structure at the node.
     * @param node node with changed activation
     */
    private void activationChanged(final XsdTreeNode node)
    {
        Object[] path = pathTo(node);
        if (this.selectedNode != null && pathTo(this.selectedNode) == null && path != null)
        {
            this.selectedNode = node;
        }
        if (path != null)
        {
            fireTreeStructureChangedIfNotModalBulk(this, path, null, null);
        }
    }

    /**
     * Handles a moved node.
     * @param node moved node
     * @param oldIndex old index of the node in the parent
     * @param newIndex new index of the node in the parent
     */
    private void nodeMoved(final XsdTreeNode node, final int oldIndex, final int newIndex)
    {
        XsdTreeNode parent = node.getParent();
        if (parent == null || !parent.isActive())
        {
            return;
        }
        Object[] path = pathTo(parent);
        if (path == null || !this.inserted.contains(node))
        {
            return;
        }
        if (isFilterActive())
        {
            fireTreeStructureChangedIfNotModalBulk(this, path, null, null);
            return;
        }
        try
        {
            fireTreeNodesRemovedIfNotModalBulk(this, path, new int[] {oldIndex}, new Object[] {node});
            fireTreeNodesInsertedIfNotModalBulk(this, path, new int[] {newIndex}, new Object[] {node});
        }
        catch (IndexOutOfBoundsException ex)
        {
            // fallback; we do not want the GUI to hang over this -- there is a hole somewhere in the registration
            fireTreeStructureChangedIfNotModalBulk(this, path, null, null);
        }
    }

    /**
     * Restores the selection after the tree table has processed a change in the tree structure. The tree table clears its
     * selection when its table model changes, which is triggered by the tree model events that keep the tree table up to date.
     * A node that is not currently visible, for example because an ancestor is collapsed, is left unselected. Selecting it
     * would expand the collapsed ancestor.
     */
    private void restoreSelection()
    {
        this.restoringSelection = true;
        try
        {
            if (this.modalBulkWork || this.treeTable == null || this.selectedNode == null)
            {
                return; // a restore queued before loading started is dropped
            }
            if (this.ignoreChanges.get())
            {
                return;
            }
            Object[] path = pathTo(this.selectedNode);
            if (path != null)
            {
                int row = this.treeTable.getTree().getRowForPath(new TreePath(path));
                if (row >= 0 && !this.treeTable.isRowSelected(row))
                {
                    this.treeTable.setRowSelectionInterval(row, row);
                }
            }
        }
        finally
        {
            this.restoringSelection = false;
        }
    }

    /**
     * Clears the selection in the tree. Any pending restoration of the selection is cancelled.
     */
    public void clearSelection()
    {
        this.selectedNode = null;
        if (this.treeTable != null)
        {
            this.treeTable.getTree().clearSelection();
        }
    }

    /**
     * Returns whether the given node is equal to, or a descendant of, the possible ancestor.
     * @param ancestor possible ancestor
     * @param node possible descendant
     * @return whether the given node is equal to, or a descendant of, the possible ancestor
     */
    private static boolean isDescendantOrSelf(final XsdTreeNode ancestor, final XsdTreeNode node)
    {
        if (ancestor == null || node == null)
        {
            return false;
        }
        for (XsdTreeNode current = node; current != null; current = current.getParent())
        {
            if (current == ancestor)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the node in the newly selected option that corresponds to the selection in the previously selected option. If no
     * corresponding node can be found, the newly selected option itself is returned.
     * @param previous previously selected option
     * @param selected newly selected option
     * @param selection selected node, which is the previous option or a descendant of it
     * @return node in the newly selected option that corresponds to the selection
     */
    private static XsdTreeNode equivalentNode(final XsdTreeNode previous, final XsdTreeNode selected,
            final XsdTreeNode selection)
    {
        if (selection == previous)
        {
            return selected;
        }
        List<XsdTreeNode> path = selection.getPath();
        int index = path.indexOf(previous);
        if (index < 0)
        {
            return selected;
        }
        XsdTreeNode equivalent = selected;
        for (int i = index + 1; i < path.size(); i++)
        {
            XsdTreeNode source = path.get(i);
            int childIndex = source.getParent() == null || source.getParent().children == null ? -1
                    : source.getParent().children.indexOf(source);
            if (childIndex < 0 || equivalent.children == null || childIndex >= equivalent.children.size())
            {
                return selected;
            }
            equivalent = equivalent.children.get(childIndex);
        }
        return equivalent;
    }

    /**
     * Marks a node and all currently existing visible descendants as inserted. This is required as nodes can be created while
     * they are not visible, e.g. options of a choice that is not selected, and become visible later without new creation
     * events.
     * @param node node that has become visible
     */
    private void markInserted(final XsdTreeNode node)
    {
        // Callers only pass nodes that are part of the visible tree, and recursion only follows visible children. Checking
        // pathTo() for every node was a significant cost when applying a filter, as it builds the full path for each node.
        this.inserted.add(node);
        for (XsdTreeNode child : visibleChildren(node))
        {
            markInserted(child);
        }
    }

    /**
     * Returns all children of the node that are visible in the current model and filter state.
     * @param parent parent node
     * @return visible children
     */
    private List<XsdTreeNode> visibleChildren(final XsdTreeNode parent)
    {
        if (this.modalBulkWork || parent == null || !parent.isActive())
        {
            return Collections.emptyList();
        }
        String filter = getActiveFilterText();
        int count = parent.getChildCount();
        if (count == 0)
        {
            return Collections.emptyList();
        }
        List<XsdTreeNode> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++)
        {
            XsdTreeNode child = parent.getChild(i);
            if (filter == null || isVisible(child, filter))
            {
                result.add(child);
            }
        }
        return result;
    }

    /**
     * Returns the active filter text in lower case, or {@code null} if no filter is active.
     * @return active filter text in lower case, or {@code null} if no filter is active
     */
    public String getActiveFilterText()
    {
        if (this.filterEnabled == null || this.filterText == null || !Boolean.TRUE.equals(this.filterEnabled.get()))
        {
            return null;
        }
        String text = this.filterText.get();
        if (!Objects.equal(text, this.filterTextSource))
        {
            this.filterTextSource = text;
            this.normalizedFilter = text == null || text.isEmpty() ? null
                    : text.toLowerCase(Locale.ROOT).replace(XsdTreeNodeUtil.THIN_SPACE, " ");
            this.visibilityCache.clear();
            this.visibilityFilter = null;
        }
        return this.normalizedFilter;
    }

    /**
     * Returns whether a search filter is currently active.
     * @return whether a search filter is currently active
     */
    public boolean isFilterActive()
    {
        return getActiveFilterText() != null;
    }

    /**
     * Returns the column to filter.
     * @return the column to filter
     */
    public String getFilterColumn()
    {
        return this.filterColumn.get();
    }

    /**
     * Returns whether a node should be visible under the supplied filter.
     * @param node node to evaluate
     * @param filter filter text (lower case)
     * @return whether the node should be visible
     */
    private boolean isVisible(final XsdTreeNode node, final String filter)
    {
        if (node == null)
        {
            return false;
        }
        if (node == this.dataStructureRoot)
        {
            return true;
        }
        if (!Objects.equal(this.visibilityFilter, filter))
        {
            this.visibilityCache.clear();
            this.visibilityFilter = filter;
        }
        Boolean cached = this.visibilityCache.get(node);
        if (cached != null)
        {
            return cached;
        }
        String col = getFilterColumn();
        String value = "Item".equals(col) ? node.toString() : ("Id".equals(col) ? (node.isIdentifiable() ? node.getId() : null)
                : (node.isEditable() ? node.getValue() : null));
        boolean visible = matchesFilter(value, filter);
        if (!visible)
        {
            int childCount = node.getChildCount();
            for (int i = 0; i < childCount && !visible; i++)
            {
                visible = isVisible(node.getChild(i), filter);
            }
        }
        this.visibilityCache.put(node, visible);
        return visible;
    }

    /**
     * Returns whether a node label matches the filter, while treating narrow spaces in labels as optional or regular spaces.
     * @param label node label
     * @param filter filter text (lower case)
     * @return whether the label matches the filter
     */
    private static boolean matchesFilter(final String label, final String filter)
    {
        if (label == null)
        {
            return false;
        }
        return containsFilter(label, filter, false) || containsFilter(label, filter, true);
    }

    /**
     * Searches for the filter in the label, optionally treating thin spaces as regular spaces. Thin spaces are otherwise
     * ignored. Matching is case-insensitive.
     * @param label label to search in
     * @param filter normalized lower-case filter text
     * @param thinAsSpace whether thin spaces should be treated as regular spaces
     * @return whether the filter is contained in the label
     */
    private static boolean containsFilter(final String label, final String filter, final boolean thinAsSpace)
    {
        char thin = XsdTreeNodeUtil.THIN_SPACE.charAt(0);
        int labelLength = label.length();
        int filterLength = filter.length();
        for (int start = 0; start < labelLength; start++)
        {
            if (!thinAsSpace && label.charAt(start) == thin)
            {
                continue;
            }
            int labelIndex = start;
            int filterIndex = 0;
            while (labelIndex < labelLength && filterIndex < filterLength)
            {
                char labelCharacter = label.charAt(labelIndex);
                if (labelCharacter == thin)
                {
                    if (!thinAsSpace)
                    {
                        labelIndex++;
                        continue;
                    }
                    labelCharacter = ' ';
                }
                if (Character.toLowerCase(labelCharacter) != filter.charAt(filterIndex))
                {
                    break;
                }
                labelIndex++;
                filterIndex++;
            }
            if (filterIndex == filterLength)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the path from the current root of the model to the given node, or {@code null} if the node is not visible in the
     * current model.
     * @param node node
     * @return path from the current root of the model to the given node, or {@code null} if the node is not visible in the
     *         current model
     */
    private Object[] pathTo(final XsdTreeNode node)
    {
        if (this.modalBulkWork || node == null || this.root == null)
        {
            return null;
        }
        List<XsdTreeNode> path = node.getPath();
        int index = path.indexOf(this.root);
        if (index < 0)
        {
            return null;
        }
        String filter = getActiveFilterText();
        if (filter != null && node != this.dataStructureRoot && !isVisible(node, filter))
        {
            return null;
        }
        for (int i = index + 1; i < path.size(); i++)
        {
            XsdTreeNode parent = path.get(i - 1);
            if (!parent.isActive() || (filter != null && !isVisible(path.get(i), filter)))
            {
                return null; // node is not part of the visible tree
            }
        }
        return path.subList(index, path.size()).toArray();
    }

    @Override
    public int getColumnCount()
    {
        return COLUMN_CLASSES.length;
    }

    @Override
    public String getColumnName(final int column)
    {
        return COLUMN_NAMES[column];
    }

    @Override
    public Class<?> getColumnClass(final int column)
    {
        return COLUMN_CLASSES[column];
    }

    @Override
    public Object getValueAt(final Object node, final int column)
    {
        if (column == TREE_COLUMN)
        {
            return node; // required for tree view of column 0
        }
        if (this.modalBulkWork)
        {
            return "";
        }
        if (column == ID_COLUMN)
        {
            if (((XsdTreeNode) node).isIdentifiable())
            {
                return ((XsdTreeNode) node).getId();
            }
            return "";
        }
        else if (column == VALUE_COLUMN)
        {
            if (((XsdTreeNode) node).isEditable())
            {
                return ((XsdTreeNode) node).getValue();
            }
            return "";
        }
        return occurs(((XsdTreeNode) node).minOccurs(), ((XsdTreeNode) node).maxOccurs());
    }

    /**
     * Creates a string to display minOccurs and maxOccurs.
     * @param minOccurs minOccurs.
     * @param maxOccurs maxOccurs.
     * @return string to display minOccurs and maxOccurs.
     */
    public String occurs(final int minOccurs, final int maxOccurs)
    {
        if (minOccurs == maxOccurs)
        {
            return Integer.toString(minOccurs);
        }
        return Integer.valueOf(minOccurs) + ".." + (maxOccurs == -1 ? "∞" : Integer.valueOf(maxOccurs));
    }

    @Override
    public Object getChild(final Object parent, final int index)
    {
        if (this.modalBulkWork)
        {
            return null; // the tree is shown empty, so Swing has no reason to ask
        }
        return visibleChildren((XsdTreeNode) parent).get(index);
    }

    @Override
    public int getChildCount(final Object parent)
    {
        return visibleChildren((XsdTreeNode) parent).size();
    }

    @Override
    public boolean isCellEditable(final Object node, final int column)
    {
        if (this.modalBulkWork)
        {
            return false;
        }
        if (column == TREE_COLUMN)
        {
            return true; // required for tree in column 0
        }
        XsdTreeNode treeNode = (XsdTreeNode) node;
        if (column == ID_COLUMN)
        {
            return treeNode.isIdentifiable() && !treeNode.isIncluded();
        }
        return treeNode.isEditable() && column == VALUE_COLUMN && !treeNode.isIncluded();
    }

    @Override
    public void setValueAt(final Object aValue, final Object node, final int column)
    {
        setValueAt(aValue, node, column, false);
    }

    /**
     * Sets an Id or value, optionally bypassing the duplicate-key check. The guarded variant is used while editing, such that
     * intermediate duplicate values are not applied. An explicit commit may bypass that guard.
     * @param aValue new value
     * @param node node on which the value is set
     * @param column column index
     * @param force whether to set the value even if it creates a duplicate key
     */
    public void setValueAt(final Object aValue, final Object node, final int column, final boolean force)
    {
        if (this.modalBulkWork)
        {
            return;
        }
        XsdTreeNode treeNode = (XsdTreeNode) node;
        String value = aValue == null ? null : aValue.toString();
        if (column == ID_COLUMN)
        {
            if (force || treeNode.canSetId(value))
            {
                treeNode.setId(value);
            }
        }
        else if (column == VALUE_COLUMN)
        {
            if (force || treeNode.canSetValue(value))
            {
                treeNode.setValue(value);
            }
        }
    }

    /**
     * Apply the column widths to a newly created tree table.
     * @param treeTable tree table.
     */
    public static void applyColumnWidth(final JTreeTable treeTable)
    {
        for (int i = 0; i < treeTable.getColumnCount(); i++)
        {
            treeTable.getColumn(COLUMN_NAMES[i]).setMinWidth(MIN_COLUMN_WIDTHS[i]);
            treeTable.getColumn(COLUMN_NAMES[i]).setPreferredWidth(PREFERRED_COLUMN_WIDTHS[i]);
        }
    }

}
