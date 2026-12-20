package org.opentrafficsim.editor;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FileDialog;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.CellEditor;
import javax.swing.DefaultCellEditor;
import javax.swing.DefaultComboBoxModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayer;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.BevelBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.CellEditorListener;
import javax.swing.event.DocumentListener;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeExpansionListener;
import javax.swing.plaf.LayerUI;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.table.DefaultTableColumnModel;
import javax.swing.table.TableColumn;
import javax.swing.text.DefaultEditorKit;
import javax.swing.tree.TreePath;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.djutils.event.EventListener;
import org.djutils.event.EventListenerMap;
import org.djutils.event.EventProducer;
import org.djutils.event.EventType;
import org.djutils.io.ResourceResolver.ResourceHandle;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.animation.data.util.IconUtil;
import org.opentrafficsim.editor.DocumentReader.DocumentResource;
import org.opentrafficsim.editor.EditorSelectionModel.SelectionSnapshot;
import org.opentrafficsim.editor.Undo.ActionType;
import org.opentrafficsim.editor.listeners.AttributesKeyListener;
import org.opentrafficsim.editor.listeners.AttributesListSelectionListener;
import org.opentrafficsim.editor.listeners.AttributesMouseListener;
import org.opentrafficsim.editor.listeners.ChangesListener;
import org.opentrafficsim.editor.listeners.FieldListener;
import org.opentrafficsim.editor.listeners.PopupValueSelectedListener;
import org.opentrafficsim.editor.listeners.ScenarioActionListener;
import org.opentrafficsim.editor.listeners.XsdTreeEditorListener;
import org.opentrafficsim.editor.listeners.XsdTreeKeyListener;
import org.opentrafficsim.editor.listeners.XsdTreeListener;
import org.opentrafficsim.editor.render.AttributeCellRenderer;
import org.opentrafficsim.editor.render.AttributesCellEditor;
import org.opentrafficsim.editor.render.StringCellRenderer;
import org.opentrafficsim.editor.render.XsdTreeCellRenderer;
import org.opentrafficsim.road.network.factory.xml.CircularDependencyException;
import org.opentrafficsim.swing.gui.Appearance;
import org.opentrafficsim.swing.gui.AppearanceApplication;
import org.opentrafficsim.swing.gui.AppearanceControlButton;
import org.opentrafficsim.swing.gui.AppearanceControlComboBox;
import org.opentrafficsim.swing.gui.AppearanceControlTextField;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.xml.sax.SAXException;

import com.google.common.base.Objects;

import de.javagl.treetable.JTreeTable;

/**
 * Editor window to load, edit and save OTS XML files. The class uses an underlying data structure that is based on the XML
 * Schema for the XML (XSD).<br>
 * <br>
 * This functionality is currently in development.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class OtsEditor extends AppearanceApplication implements EventProducer, OtsEditorProperties
{

    /** Serialization version UID. */
    private static final long serialVersionUID = 20230217L;

    /** Event when a new file is started. */
    public static final EventType NEW_FILE = new EventType("NEWFILE",
            new MetaData("New file", "New file", new ObjectDescriptor("Root", "New root element", XsdTreeNodeRoot.class)));

    /** Event when the selection in the tree is changed. */
    public static final EventType SELECTION_CHANGED =
            new EventType("SELECTIONCHANGED", new MetaData("Selection", "Selection changed",
                    new ObjectDescriptor("Selection", "Selection snapshot", EditorSelectionModel.SelectionSnapshot.class)));

    /** Event when a mouse event took place on a node. */
    public static final EventType MOUSE_EVENT = new EventType("MOUSE_EVENT",
            new MetaData("MouseEvent", "Mouse event on node",
                    new ObjectDescriptor("Concerned node", "Concerned node", XsdTreeNode.class),
                    new ObjectDescriptor("Mouse event", "Mouse event", MouseEvent.class)));

    /** Width of the divider between parts of the screen. */
    private static final int DIVIDER_SIZE = 4;

    /** Whether to update the windows as the split is being dragged. */
    private static final boolean UPDATE_SPLIT_WHILE_DRAGGING = true;

    /** Standard icon size. */
    public static final int ICON_SIZE = 18;

    /** Standard square button dimension. */
    private static final Dimension BUTTON_DIMENSION = new Dimension(24, 24);

    /** Worker for off-EDT calculation work and/or bulk work. */
    private final Worker worker = new Worker();

    /**
     * Listener that clears the highlight when the highlighted node is no longer a valid part of the tree, e.g. when undoing the
     * creation of the node turns it into an inactive placeholder.
     */
    private final EventListener highlightValidityListener = (event) ->
    {
        if (this.worker.modalBulk)
        {
            return; // the tree is being built on another thread; no highlight can be valid
        }
        XsdTreeNode highlight = getHighlight();
        if (highlight != null && !isValidHighlight(highlight))
        {
            setHighlight(null);
        }
    };

    /** Indent for first item shown in drop-down. */
    private int dropdownIndent = 0;

    /** All items eligible to be shown in a drop-down, i.e. they match the currently typed value. */
    private List<String> dropdownOptions = new ArrayList<>();

    /** Listener on text field editor that can remove itself. */
    private FieldListener fieldListener;

    /** Map of listeners for {@code EventProducer}. */
    private final EventListenerMap listenerMap = new EventListenerMap();

    /** Main split pane. */
    private final JSplitPane leftRightSplitPane;

    /** Main tabbed pane at the left-hand side. */
    private final JTabbedPane visualizationPane;

    /** Layer around the visualization pane, which can freeze what it shows while a file is being loaded. */
    private final JLayer<JTabbedPane> visualizationLayer;

    /** Freezes the visualization pane, so it is not painted from a network that is being built on another thread. */
    private final FreezeUI visualizationFreeze = new FreezeUI();

    /** Title of the tab selected at the previous tab change. */
    private String focusedTab;

    /** Actions invoked when the corresponding tab loses focus, before other tab change handling. */
    private final Map<String, List<Runnable>> tabReleaseActions = new LinkedHashMap<>();

    /** Actions invoked when the corresponding tab is selected, before other tab change handling. */
    private final Map<String, List<Runnable>> tabSelectActions = new LinkedHashMap<>();

    /** Split pane on the right-hand side. */
    private final JSplitPane rightSplitPane;

    /** Search toggle button. */
    private final JToggleButton searchToggle;

    /** Search field. */
    private final JTextField search;

    /** Selection of what column to search. */
    private final JComboBox<String> searchColumn;

    /** Scenario selection. */
    private final JComboBox<ScenarioWrapper> scenario;

    /** Eval wrapper, which maintains input parameters and notifies all dependent objects on changes. */
    private final EvalWrapper evalWrapper;

    /** Listener to changes in the current tree. */
    private ChangesListener changesListener;

    /** Tree table at the top in the right-hand side. */
    private JTreeTable treeTable;

    /** Table for attributes at the bottom of the right-hand side. */
    private final JTable attributesTable;

    /** Model of the table for attributes. */
    private final AttributesTableModel attributesTableModel = new AttributesTableModel();

    /** Canonical selection model for tree/attributes/navigation. */
    private final EditorSelectionModel selectionModel = new EditorSelectionModel();

    /** Status label. */
    private final JLabel statusLabel;

    /** Prevents a pop-up when an expand node is being clicked. */
    private boolean mayPresentChoice = true;

    /** Node for which currently a choice pop-up is being shown, {@code null} if there is none. */
    private XsdTreeNode choiceNode;

    /** Map of custom icons, to be loaded as the icon for a node is being composed based in its properties. */
    private Map<String, Icon> customIcons = new LinkedHashMap<>();

    /** Icon for in question dialog. */
    private final Icon questionIcon = IconUtil.of("Question24.png").get();

    /** Dialogs. */
    private final Dialogs dialogs = new Dialogs(this);

    /** Root node of the XSD file. */
    private Document xsdDocument;

    /** Last file that was loaded or saved, {@code null} if no file is known. */
    private Path lastPath;

    /** Whether there is unsaved content. */
    private boolean unsavedChanges = false;

    /** Undo unit, storing all actions. */
    private Undo undo;

    /** Whether updates of XsdTreeNode.expanded from tree events are temporarily suppressed. */
    private boolean suppressExpansionStateUpdates = false;

    /** Auto save scheduler. */
    private ScheduledExecutorService autosave;

    /** Number of auto-save request. */
    private AtomicLong autosaveRequest = new AtomicLong(0L);

    /** Navigation (F3/F4). */
    private final Navigation navigation = new Navigation(this, PROPERTIES_STORE.getInteger(MAX_NAVIGATE_STEPS_KEY));

    // copy/paste

    /** Node in clip-board (sort of...). */
    private XsdTreeNode clipboard;

    /** Whether the node in the clip-board was cut. */
    private boolean cut;

    /** Actions that can be performed on the editor. */
    private Actions actions;

    /** Menu with recent files. */
    private JMenu recentFilesMenu;

    /**
     * List of root properties, such as xmlns:ots="http://www.opentrafficsim.org/ots". Keys at uneven indices and values at even
     * indices.
     */
    private final List<String> properties = new ArrayList<>();

    /**
     * Constructor.
     * @throws IOException when a resource could not be loaded.
     */
    public OtsEditor() throws IOException
    {
        super();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE); // only exit after possible confirmation in case of unsaved changes
        addWindowListener(new WindowAdapter()
        {
            @Override
            public void windowClosing(final WindowEvent e)
            {
                exit();
            }
        });

        // split panes
        this.leftRightSplitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, UPDATE_SPLIT_WHILE_DRAGGING);
        this.leftRightSplitPane.setDividerSize(DIVIDER_SIZE);
        this.leftRightSplitPane.setResizeWeight(0.5);
        makeClickFlippable(this.leftRightSplitPane);
        add(this.leftRightSplitPane);
        this.rightSplitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, UPDATE_SPLIT_WHILE_DRAGGING);
        this.rightSplitPane.setDividerSize(DIVIDER_SIZE);
        this.rightSplitPane.setResizeWeight(0.5);
        this.rightSplitPane.setAlignmentX(0.5f);
        this.rightSplitPane.setPreferredSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        this.rightSplitPane.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        makeClickFlippable(this.rightSplitPane);
        JPanel rightContainer = new JPanel();
        rightContainer.setLayout(new BoxLayout(rightContainer, BoxLayout.Y_AXIS));
        rightContainer.setBorder(new LineBorder(null, -1));

        // visualization pane
        UIManager.getInsets("TabbedPane.contentBorderInsets").set(-1, -1, 1, -1);
        this.visualizationPane = new JTabbedPane(JTabbedPane.BOTTOM, JTabbedPane.SCROLL_TAB_LAYOUT);
        this.visualizationPane.setPreferredSize(new Dimension(900, 900));
        this.visualizationPane.setBorder(new LineBorder(Color.BLACK, 0));
        this.visualizationLayer = new JLayer<>(this.visualizationPane, this.visualizationFreeze);
        this.leftRightSplitPane.setLeftComponent(this.visualizationLayer);
        // Registered before any tab is added, so tab actions run before other tab change handlers.
        this.visualizationPane.addChangeListener((e) ->
        {
            int index = this.visualizationPane.getSelectedIndex();
            String newTab = index < 0 ? null : this.visualizationPane.getTitleAt(index);
            if (Objects.equal(this.focusedTab, newTab))
            {
                return;
            }
            String oldTab = this.focusedTab;
            this.focusedTab = newTab;
            if (oldTab != null)
            {
                runTabActions(this.tabReleaseActions.get(oldTab));
            }
            runTabActions(this.tabSelectActions.get(newTab));
        });

        // search, scenario and controls
        JPanel searchWrapper = new JPanel(); // new BorderLayout()
        searchWrapper.setLayout(new BoxLayout(searchWrapper, BoxLayout.X_AXIS));
        searchWrapper.setOpaque(false);
        searchWrapper.setBorder(BorderFactory.createEmptyBorder(1, 3, 2, 4));
        searchWrapper.setVisible(false);
        this.search = new AppearanceControlTextField();
        this.search.getDocument().addDocumentListener(Actions.documentListener(() -> refreshTreeFilter()));
        this.search.setMinimumSize(new Dimension(190, 22));
        this.search.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        this.search.setPreferredSize(new Dimension(500, 22));
        this.searchColumn = new AppearanceControlComboBox<>();
        this.searchColumn.setModel(new DefaultComboBoxModel<String>(new String[] {"Item", "Id", "Value"}));
        this.searchColumn.setToolTipText("Column to search");
        this.searchColumn.addActionListener((a) -> refreshTreeFilter());
        this.searchColumn.setMinimumSize(new Dimension(72, 22));
        this.searchColumn.setMaximumSize(new Dimension(72, 22));
        this.searchColumn.setPreferredSize(new Dimension(72, 22));
        searchWrapper.add(this.search);
        searchWrapper.add(Box.createHorizontalStrut(2));
        searchWrapper.add(this.searchColumn);
        this.searchToggle = new JToggleButton(IconUtil.of("Search24.png").imageSize(ICON_SIZE, ICON_SIZE).get());
        this.searchToggle.setMinimumSize(BUTTON_DIMENSION);
        this.searchToggle.setMaximumSize(BUTTON_DIMENSION);
        this.searchToggle.setPreferredSize(BUTTON_DIMENSION);
        this.searchToggle.setToolTipText("Filter nodes in the tree");
        this.searchToggle.setFocusPainted(false);
        this.searchToggle.addActionListener((a) ->
        {
            TreePath selectedPath = this.treeTable == null ? null : this.treeTable.getTree().getSelectionPath();
            XsdTreeNode selectedNode = selectedPath == null ? null : (XsdTreeNode) selectedPath.getLastPathComponent();
            boolean filterActive = this.searchToggle.isSelected();
            searchWrapper.setVisible(filterActive);
            refreshTreeFilter();
            rightContainer.revalidate();
            EdtQueue.invokeLater(() -> restoreSelectionAfterFilterToggle(selectedNode, filterActive));
        });
        JPanel controlsContainer = new JPanel();
        controlsContainer.add(Box.createHorizontalStrut(4));
        controlsContainer.add(this.searchToggle);
        controlsContainer.add(Box.createHorizontalStrut(2));
        controlsContainer.add(Box.createHorizontalGlue()); // right-aligns everything
        controlsContainer.setLayout(new BoxLayout(controlsContainer, BoxLayout.X_AXIS));
        controlsContainer.setBorder(new LineBorder(null, -1));
        controlsContainer.setMinimumSize(new Dimension(240, 28));
        controlsContainer.setPreferredSize(new Dimension(300, 28));
        controlsContainer.add(new JLabel("Scenario: "));
        this.scenario = new AppearanceControlComboBox<>();
        this.evalWrapper = new EvalWrapper(this, () -> this.scenario.getItemAt(this.scenario.getSelectedIndex()));
        this.selectionModel.addListener((event) ->
        {
            SelectionSnapshot selection = (SelectionSnapshot) event.getContent();
            this.navigation.setCoupledNode(selection.coupledNavigationNode(), selection.coupledFromNode(),
                    selection.coupledFromAttribute());
            fireEvent(SELECTION_CHANGED, selection);
        }, EditorSelectionModel.SELECTION_CHANGED);
        this.attributesTableModel.bindSelectionModel(this.selectionModel);
        this.scenario.addItem(new ScenarioWrapper(null));
        this.scenario.setMinimumSize(new Dimension(50, 22));
        this.scenario.setMaximumSize(new Dimension(250, 22));
        this.scenario.setPreferredSize(new Dimension(200, 22));
        this.scenario.addActionListener(new ScenarioActionListener(this, this.visualizationPane, this.evalWrapper));
        populateControls(controlsContainer);
        rightContainer.add(controlsContainer);
        rightContainer.add(searchWrapper);
        rightContainer.add(this.rightSplitPane);
        this.leftRightSplitPane.setRightComponent(rightContainer);

        setTreeUI();

        // empty tree table
        XsdTreeTableModel emptyModel = new XsdTreeTableModel(null, this.evalWrapper, this.searchToggle::isSelected,
                this.search::getText, () -> (String) this.searchColumn.getSelectedItem(), this.worker);
        this.treeTable = new AppearanceControlTreeTable(emptyModel);
        emptyModel.setTreeTable(this.treeTable);
        XsdTreeTableModel.applyColumnWidth(this.treeTable);
        this.rightSplitPane.setTopComponent(new JScrollPane(this.treeTable));

        // attributes table
        this.attributesTable = createAttributesTable();
        this.rightSplitPane.setBottomComponent(new JScrollPane(this.attributesTable));
        this.actions = new Actions(this, this.attributesTable);

        // wire the tree table once; initializeTree() only replaces the model/root afterwards
        setupTreeTable();

        new AttributesKeyListener(this, this.attributesTable);

        addMenuBar();

        this.statusLabel = new StatusLabel();
        this.statusLabel.setHorizontalAlignment(SwingConstants.LEFT);
        this.statusLabel.setBorder(new BevelBorder(BevelBorder.LOWERED));
        add(this.statusLabel, BorderLayout.SOUTH);
        removeStatusLabel();

        registerEvaluationListener();
        pack();
    }

    /**
     * Makes the divider clickable causing the panel to exchange screen size the other way around.
     * @param pane split pane to make click-flippable.
     */
    private static void makeClickFlippable(final JSplitPane pane)
    {
        ((BasicSplitPaneUI) pane.getUI()).getDivider().addMouseListener(new MouseAdapter()
        {
            @Override
            public void mouseClicked(final MouseEvent e)
            {
                int size = pane.getOrientation() == JSplitPane.HORIZONTAL_SPLIT ? pane.getWidth() : pane.getHeight();
                int target = size - pane.getDividerLocation();
                int minimum = pane.getMinimumDividerLocation();
                int maximum = pane.getMaximumDividerLocation();
                pane.setDividerLocation(Math.min(Math.max(target, minimum), maximum));
            }
        });
    }

    /**
     * Populates controls container.
     * @param controlsContainer controls container
     */
    private void populateControls(final JPanel controlsContainer)
    {
        controlsContainer.add(this.scenario);
        controlsContainer.add(Box.createHorizontalStrut(2));
        JButton playRun = new AppearanceControlButton(IconUtil.of("Play24.png").imageSize(ICON_SIZE, ICON_SIZE).get());
        playRun.setToolTipText("Run single run");
        playRun.setMinimumSize(BUTTON_DIMENSION);
        playRun.setMaximumSize(BUTTON_DIMENSION);
        playRun.setPreferredSize(BUTTON_DIMENSION);
        playRun.addActionListener((a) -> runSingle());
        controlsContainer.add(playRun);
        JButton playScenario = new AppearanceControlButton(IconUtil.of("Next24.png").imageSize(ICON_SIZE, ICON_SIZE).get());
        playScenario.setToolTipText("Run scenario (batch)");
        playScenario.setMinimumSize(BUTTON_DIMENSION);
        playScenario.setMaximumSize(BUTTON_DIMENSION);
        playScenario.setPreferredSize(BUTTON_DIMENSION);
        playScenario.addActionListener((a) -> runBatch(false));
        controlsContainer.add(playScenario);
        JButton playAll = new AppearanceControlButton(IconUtil.of("Step24.png").imageSize(ICON_SIZE, ICON_SIZE).get());
        playAll.setToolTipText("Run all");
        playAll.setMinimumSize(BUTTON_DIMENSION);
        playAll.setMaximumSize(BUTTON_DIMENSION);
        playAll.setPreferredSize(BUTTON_DIMENSION);
        playAll.addActionListener((a) -> runBatch(true));
        controlsContainer.add(playAll);
        controlsContainer.add(Box.createHorizontalStrut(4));
    }

    /**
     * Sets tree UI values.
     */
    private static void setTreeUI()
    {
        // There is likely a better way to do this, but setting the icons specific on the tree is impossible for collapsed and
        // expanded. Also in that case after removal of a node, the tree appearance gets reset and java default icons appear.
        // This happens to the leaf/open/closed icons that can be set on the tree. This needs to be done before the JTreeTable
        // is created, otherwise it loads normal default icons.
        UIManager.put("Tree.collapsedIcon", IconUtil.of("Collapsed24.png").imageSize(ICON_SIZE, ICON_SIZE).get());
        UIManager.put("Tree.expandedIcon", IconUtil.of("Expanded24.png").imageSize(ICON_SIZE, ICON_SIZE).get());
        UIManager.put("Tree.paintLines", false);
        UIManager.put("Tree.rightChildIndent", 7);
    }

    /**
     * Refreshes the tree model after a search filter state change.
     */
    private void refreshTreeFilter()
    {
        if (this.treeTable != null && this.treeTable.getTree().getModel() instanceof XsdTreeTableModel model)
        {
            model.refresh();
            EdtQueue.invokeLater(() ->
            {
                XsdTreeNode root = (XsdTreeNode) model.getRoot();
                if (root != null)
                {
                    restoreExpansion(root, new TreePath(root));
                }
            });
        }
    }

    /**
     * Returns the invalid cell color.
     * @return the invalid cell color
     */
    public static Color getInvalidColor()
    {
        return PROPERTIES_STORE.getColor(INVALID_COLOR_KEY);
    }

    /**
     * Returns the expression cell color.
     * @return the expression cell color
     */
    public static Color getExpressionColor()
    {
        return PROPERTIES_STORE.getColor(EXPRESSION_COLOR_KEY);
    }

    /**
     * Returns the inactive cell color.
     * @return the inactive cell color
     */
    public static Color getInactiveColor()
    {
        return PROPERTIES_STORE.getColor(INACTIVE_COLOR_KEY);
    }

    /**
     * Returns the worker for bulk or background work.
     * @return worker
     */
    public Worker getWorker()
    {
        return this.worker;
    }

    /**
     * Run a single simulation run.
     */
    private void runSingle()
    {
        XsdTreeNodeRoot root = ((XsdTreeTableModel) this.treeTable.getTree().getModel()).getDataRoot();
        if (!root.isValid())
        {
            dialogs().showInvalidToRunMessage();
            return;
        }
        autosave(root);
        int index = this.scenario.getSelectedIndex();
        try
        {
            OtsEditor.this.evalWrapper.setDirty();
            if (OtsEditor.this.evalWrapper.getFresh() == null)
            {
                dialogs().showInvalidToRunMessage();
                return;
            }
        }
        catch (CircularDependencyException ex)
        {
            dialogs().showCircularInputParameters(ex.getMessage());
            return;
        }
        File file;
        try
        {
            file = File.createTempFile("ots_", ".xml");
        }
        catch (IOException exception)
        {
            dialogs().showUnableToRunFromTempFile();
            return;
        }
        save(file, root, false);

        if (index == 0)
        {
            OtsRunner.runSingle(file, null, this);
        }
        else
        {
            String selectedScenario = this.scenario.getItemAt(index).scenarioNode().getId();
            OtsRunner.runSingle(file, selectedScenario, this);
        }
        file.delete();
    }

    /**
     * Batch run.
     * @param all all scenarios, or only the selected scenario.
     */
    protected void runBatch(final boolean all)
    {
        XsdTreeNodeRoot root = ((XsdTreeTableModel) this.treeTable.getTree().getModel()).getDataRoot();
        if (!root.isValid())
        {
            dialogs().showInvalidToRunMessage();
            return;
        }
        autosave(root);
        // TODO should probably create a utility to run from XML as demo fromXML, but with batch function too
        if (all)
        {
            System.out.println("Running all.");
        }
        else
        {
            int index = this.scenario.getSelectedIndex();
            if (index == 0)
            {
                System.out.println("Running all runs of the default scenario.");
            }
            else
            {
                System.out.println("Running all runs of scenario " + this.scenario.getItemAt(index) + ".");
            }
        }
    }

    /**
     * Returns the undo unit.
     * @return undo unit.
     */
    public Undo getUndo()
    {
        return this.undo;
    }

    /**
     * Collapses the given node, if expanded.
     * @param node node
     */
    public void collapse(final XsdTreeNode node)
    {
        TreePath path = this.treeTable.getTree().getSelectionPath();
        if (this.treeTable.getTree().isExpanded(path))
        {
            actions().getNodeActions().toggleExpansion(node, path, true);
        }
    }

    /**
     * Selects the given node in the tree.
     * @param node node
     * @param attribute attribute name, may be {@code null} to just show the node
     */
    public void select(final XsdTreeNode node, final String attribute)
    {
        show(node, attribute, false);
    }

    /**
     * Clears the selection in the tree, and with that the attributes table.
     */
    public void clearSelection()
    {
        setHighlight(null);
        ((XsdTreeTableModel) this.treeTable.getTree().getModel()).clearSelection();
        this.selectionModel.clearSelection();
    }

    /**
     * Shows and selects the given node in the tree.
     * @param node node
     * @param attribute attribute name, may be {@code null} to just show the node
     */
    public void show(final XsdTreeNode node, final String attribute)
    {
        show(node, attribute, true);
    }

    /**
     * Shows and selects the given node in the tree.
     * @param node node
     * @param attribute attribute name, may be {@code null} to just show the node
     * @param scroll whether to scroll to the element
     */
    private void show(final XsdTreeNode node, final String attribute, final boolean scroll)
    {
        if (node == null)
        {
            this.selectionModel.clearSelection();
            this.attributesTable.getSelectionModel().clearSelection();
            return;
        }
        Object root = this.treeTable.getTree().getModel().getRoot();
        if (node.getParent() == null && node != root)
        {
            return; // trying to show node that is in collapsed part of the tree
        }
        if (this.treeTable.isEditing())
        {
            CellEditor editor = this.treeTable.getCellEditor();
            if (editor != null)
            {
                editor.stopCellEditing();
            }
        }
        if (this.attributesTable.isEditing())
        {
            CellEditor editor = this.attributesTable.getCellEditor();
            if (editor != null)
            {
                editor.stopCellEditing();
            }
        }
        List<XsdTreeNode> nodePath = node.getPath();
        int rootIndex = nodePath.indexOf(root);
        if (rootIndex < 0)
        {
            if (!scroll)
            {
                // not part of current tree route and !scroll means we do not want to alter the shown tree
                return;
            }
            ((XsdTreeTableModel) this.treeTable.getTree().getModel()).setRoot(null);
            EdtQueue.invokeLater(() -> show(node, attribute, scroll));
            return;
        }
        if (rootIndex > 0)
        {
            nodePath = nodePath.subList(rootIndex, nodePath.size());
        }
        TreePath path = new TreePath(nodePath.toArray());
        if (scroll)
        {
            if (nodePath.size() > 1)
            {
                this.treeTable.getTree().expandPath(new TreePath(nodePath.subList(0, nodePath.size() - 1).toArray()));
            }
            this.treeTable.getTree().setSelectionPath(path);
            this.treeTable.getTree().scrollPathToVisible(path);
            Rectangle bounds = this.treeTable.getTree().getPathBounds(path);
            if (bounds == null)
            {
                return; // trying to show node that is in collapsed part of the tree
            }
            bounds.x += this.treeTable.getX();
            bounds.y += this.treeTable.getY();
            ((JComponent) this.treeTable.getParent()).scrollRectToVisible(bounds);
        }
        else if (this.treeTable.getTree().isVisible(path))
        {
            this.treeTable.getTree().setSelectionPath(path);
        }
        XsdTreeNode selectedNode = node.isActive() || node.isIncluded() ? node : null;
        this.selectionModel.setSelection(selectedNode, attribute);
        if (selectedNode != null && attribute != null)
        {
            int index = selectedNode.getAttributeIndexByName(attribute);
            if (index >= 0 && index < this.attributesTable.getRowCount())
            {
                this.attributesTable.setRowSelectionInterval(index, index);
            }
            else
            {
                this.attributesTable.getSelectionModel().clearSelection();
            }
        }
        else
        {
            this.attributesTable.getSelectionModel().clearSelection();
        }
    }

    /**
     * Highlight node. A node that is not (or no longer) a valid part of the tree, such as an inactive placeholder, clears the
     * highlight.
     * @param node highlighted node, may be {@code null}
     */
    public void setHighlight(final XsdTreeNode node)
    {
        XsdTreeNode highlight = node == null || isValidHighlight(node) ? node : null;
        XsdTreeTableModel model = (XsdTreeTableModel) this.treeTable.getTree().getModel();
        XsdTreeNode wasRoot = (XsdTreeNode) model.getRoot();
        model.setRoot(highlight);
        XsdTreeNode isRoot = (XsdTreeNode) model.getRoot();
        if (!Objects.equal(wasRoot, isRoot))
        {
            restoreExpansion(isRoot, new TreePath(isRoot));
            this.selectionModel.clearSelection();
            this.attributesTable.getSelectionModel().clearSelection();
        }
    }

    /**
     * Returns whether the node can be the root of the tree view, i.e. it is active (or included), all its ancestors are active,
     * and it is still a child of its parent.
     * @param node node
     * @return whether the node can be the root of the tree view
     */
    private boolean isValidHighlight(final XsdTreeNode node)
    {
        if (this.treeTable == null)
        {
            return false;
        }
        XsdTreeNode dataRoot = ((XsdTreeTableModel) this.treeTable.getTree().getModel()).getDataRoot();
        XsdTreeNode current = node;
        while (current != null)
        {
            if (!(current.isActive() || current.isIncluded()))
            {
                return false;
            }
            if (current == dataRoot)
            {
                return true;
            }
            XsdTreeNode parent = current.getParent();
            if (parent == null || !parent.isActive() || !parent.getChildren().contains(current))
            {
                return false; // removed from the tree, or an option of a choice that is no longer selected
            }
            current = parent;
        }
        return false;
    }

    /**
     * Returns the highlighted node, or {@code null} if no highlight.
     * @return the highlighted node, or {@code null} if no highlight
     */
    public XsdTreeNode getHighlight()
    {
        XsdTreeTableModel model = (XsdTreeTableModel) this.treeTable.getTree().getModel();
        XsdTreeNode node = (XsdTreeNode) model.getRoot();
        return node instanceof XsdTreeNodeRoot ? null : node;
    }

    /**
     * Restore node expansion while suppressing updates to persisted expansion-state flags.
     * @param node node
     * @param path path
     */
    private void restoreExpansion(final XsdTreeNode node, final TreePath path)
    {
        boolean topLevel = !this.suppressExpansionStateUpdates;
        if (topLevel)
        {
            this.suppressExpansionStateUpdates = true;
        }
        try
        {
            if (node.expanded)
            {
                this.treeTable.getTree().expandPath(path);
            }
            if (node.getChildCount() > 0)
            {
                for (XsdTreeNode child : node.getChildren())
                {
                    restoreExpansion(child, path.pathByAddingChild(child));
                }
            }
        }
        finally
        {
            if (topLevel)
            {
                this.suppressExpansionStateUpdates = false;
            }
        }
    }

    /**
     * Invalidate the entire tree and repaint both the tree and attributes table. This method may take a bit of time. Be careful
     * and conservative in invoking this method on the Swing EDT. Consider invoking with {@link EdtQueue#invokeLater}.
     */
    public void invalidateAndRepaint()
    {
        if (this.worker.modalBulk)
        {
            return; // the data structure is being built on another thread; finishModalBulk() invalidates once it is complete
        }
        if (!SwingUtilities.isEventDispatchThread())
        {
            EdtQueue.invokeLater(this::invalidateAndRepaint);
            return;
        }
        XsdTreeNodeRoot root = ((XsdTreeTableModel) this.treeTable.getTree().getModel()).getDataRoot();
        if (root != null)
        {
            root.invalidateAll();
        }
        this.treeTable.repaint();
        this.attributesTable.repaint();
    }

    /**
     * Sets a status label.
     * @param label status label.
     */
    public void setStatusLabel(final String label)
    {
        if (this.worker.modalBulk)
        {
            return; // the data structure is being built on another thread; finishModalBulk() sets the final status afterwards
        }
        this.statusLabel.setText(label);
    }

    /**
     * Removes the status label.
     */
    public void removeStatusLabel()
    {
        this.statusLabel.setText(" ");
    }

    /**
     * Create attributes table.
     * @return attributes table
     */
    private JTable createAttributesTable()
    {
        DefaultTableColumnModel columns = new DefaultTableColumnModel();
        for (int i = 0; i < this.attributesTableModel.getColumnCount(); i++)
        {
            TableColumn column = new TableColumn(i);
            column.setHeaderValue(this.attributesTableModel.getColumnName(i));
            columns.addColumn(column);
        }
        JTable table = new JTable(this.attributesTableModel, columns)
        {
            /** Serialization version UID. */
            private static final long serialVersionUID = 20260215L;

            @Override
            public void setBackground(final Color bg)
            {
                super.setBackground(bg);
                setGridColor(bg);
            }
        };
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.putClientProperty("terminateEditOnFocusLost", true);
        table.setDefaultRenderer(String.class,
                new AttributeCellRenderer(IconUtil.of("Information24.png").imageSize(16, 16).get()));
        AttributesCellEditor editor = new AttributesCellEditor(table, this);
        table.setDefaultEditor(String.class, editor);
        table.addMouseListener(new AttributesMouseListener(this, table));
        table.getSelectionModel().addListSelectionListener(new AttributesListSelectionListener(this, table));
        AttributesTableModel.applyColumnWidth(table);
        return table;
    }

    /**
     * Adds the menu bar.
     */
    private void addMenuBar()
    {
        JMenuBar menuBar = new JMenuBar();
        setJMenuBar(menuBar);
        JMenu fileMenu = new JMenu("File");
        menuBar.add(fileMenu);
        JMenuItem newFile = new JMenuItem("New");
        newFile.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_N, ActionEvent.CTRL_MASK));
        fileMenu.add(newFile);
        newFile.addActionListener((a) -> newFile());
        JMenuItem open = new JMenuItem("Open...");
        open.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_O, ActionEvent.CTRL_MASK));
        fileMenu.add(open);
        open.addActionListener((a) -> openFile());
        this.recentFilesMenu = new JMenu("Recent files");
        updateRecentFileMenu();
        fileMenu.add(this.recentFilesMenu);
        JMenuItem save = new JMenuItem("Save");
        save.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_S, ActionEvent.CTRL_MASK));
        fileMenu.add(save);
        save.addActionListener((a) -> saveFile());
        JMenuItem saveAs = new JMenuItem("Save as...");
        fileMenu.add(saveAs);
        saveAs.addActionListener(
                (a) -> saveFileAs(((XsdTreeTableModel) OtsEditor.this.treeTable.getTree().getModel()).getDataRoot(), true));
        fileMenu.add(new JSeparator());
        JMenuItem propertiesItem = new JMenuItem("Properties...");
        fileMenu.add(propertiesItem);
        propertiesItem.addActionListener((a) -> new PropertiesDialog(this, this.properties, this.questionIcon));
        fileMenu.add(new JSeparator());
        JMenuItem exit = new JMenuItem("Exit");
        fileMenu.add(exit);
        exit.addActionListener((a) -> exit());

        JMenu editMenu = new JMenu("Edit");
        menuBar.add(editMenu);
        JMenuItem undoItem = new JMenuItem("Undo");
        undoItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Z, ActionEvent.CTRL_MASK));
        editMenu.add(undoItem);
        undoItem.addActionListener((a) -> OtsEditor.this.undo.undo());
        JMenuItem redoItem = new JMenuItem("Redo");
        redoItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Y, ActionEvent.CTRL_MASK));
        editMenu.add(redoItem);
        redoItem.addActionListener((a) -> OtsEditor.this.undo.redo());
        this.undo = new Undo(this, undoItem, redoItem);

        JMenu navigateMenu = new JMenu("Navigate");
        menuBar.add(navigateMenu);
        navigateMenu.add(new JMenuItem(this.navigation.getGoBackAction()));
        navigateMenu.add(new JMenuItem(this.navigation.getGotoCoupledNodeAction()));
    }

    /**
     * Updates the recent file menu.
     */
    private void updateRecentFileMenu()
    {
        this.recentFilesMenu.removeAll();
        List<String> files = PROPERTIES_STORE.getList(RECENT_FILES_KEY);
        if (!files.isEmpty())
        {
            for (String file : files)
            {
                JMenuItem item = new JMenuItem(file);
                item.addActionListener((i) ->
                {
                    if (!this.unsavedChanges || dialogs().confirmDiscardChanges())
                    {
                        Path path;
                        try
                        {
                            path = Path.of(file).normalize().toAbsolutePath();
                        }
                        catch (InvalidPathException exception)
                        {
                            if (dialogs().confirmRemoveRecentFile())
                            {
                                PROPERTIES_STORE.removeFromList(RECENT_FILES_KEY, file);
                                updateRecentFileMenu();
                            }
                            return;
                        }
                        if (loadFile(path.toFile(), "File loaded") == null)
                        {
                            setCurrentFile(path);
                        }
                        else if (dialogs().confirmRemoveRecentFile())
                        {
                            PROPERTIES_STORE.removeFromList(RECENT_FILES_KEY, file);
                            updateRecentFileMenu();
                        }
                    }
                });
                this.recentFilesMenu.add(item);
            }
            this.recentFilesMenu.add(new JSeparator());
        }
        JMenuItem item = new JMenuItem("Clear history");
        item.setEnabled(!files.isEmpty());
        item.addActionListener((i) ->
        {
            if (dialogs().confirmClearRecentFiles())
            {
                PROPERTIES_STORE.clearProperty(RECENT_FILES_KEY);
                updateRecentFileMenu();
            }
        });
        this.recentFilesMenu.add(item);
    }

    /**
     * Register eval listener.
     */
    private void registerEvaluationListener()
    {
        this.evalWrapper.addListener(() ->
        {
            if (!this.worker.bulkWork() && !this.worker.modalBulk)
            {
                EdtQueue.invokeLater(() ->
                {
                    // because any node value or attribute may become invalid from an expression returning something invalid
                    if (!this.worker.modalBulk) // modal bulk work started after this was queued; finishModalBulk() invalidates
                    {
                        invalidateAndRepaint();
                    }
                });
            }
        });
    }

    /**
     * Sets coupled node from user action, i.e. the node that contains the key value to which a user selected node with keyref
     * refers to.
     * @param toNode key node that is coupled to from a keyref node, may be {@code null}.
     * @param fromNode keyref node that is coupled from to a key node, may be {@code null}.
     * @param fromAttribute attribute in keyref node that refers to coupled node, may be {@code null}.
     */
    public void setCoupledNode(final XsdTreeNode toNode, final XsdTreeNode fromNode, final String fromAttribute)
    {
        this.navigation.setCoupledNode(toNode, fromNode, fromAttribute);
    }

    /**
     * Returns the canonical editor selection model.
     * @return canonical editor selection model
     */
    public EditorSelectionModel getSelectionModel()
    {
        return this.selectionModel;
    }

    /**
     * Sets whether there are unsaved changes, resulting in a * in the window name, and confirmation pop-ups upon file changes.
     * @param unsavedChanges whether there are unsaved changes.
     */
    public void setUnsavedChanges(final boolean unsavedChanges)
    {
        if (this.worker.modalBulk)
        {
            return;
        }
        this.unsavedChanges = unsavedChanges;
        StringBuilder title = new StringBuilder("OTS | The Open Traffic Simulator | Editor");
        if (this.lastPath != null)
        {
            title.append(" (").append(this.lastPath).append(")");
        }
        if (this.unsavedChanges)
        {
            title.append(" *");
        }
        setTitle(title.toString());
    }

    /**
     * Sets a new schema in the GUI.
     * @param xsdDocument main node from an XSD schema file.
     * @throws IOException when a resource could not be loaded.
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    public void setSchema(final Document xsdDocument) throws IOException
    {
        this.xsdDocument = xsdDocument;
        this.undo.setIgnoreChanges(true);
        initializeTree();
        this.undo.clear();
        setStatusLabel("Schema " + xsdDocument.getBaseURI() + " loaded");
        setVisible(true);
        this.leftRightSplitPane.setDividerLocation(0.65);
        this.rightSplitPane.setDividerLocation(0.75);
        setAppearance(getAppearance());
        EdtQueue.invokeLater(this::checkAutosave);
    }

    /**
     * Checks for "autosave*.xml" files in the temporary directory.
     */
    private void checkAutosave()
    {
        Path tmpPath = autosaveDirectory();
        try
        {
            Files.createDirectories(tmpPath);
        }
        catch (IOException ioe)
        {
            // skip presenting user with autosave, but also do not delete file
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(tmpPath, "autosave*.xml"))
        {
            Iterator<Path> it = stream.iterator();
            if (it.hasNext())
            {
                File file = it.next().toFile();
                Path source = autosaveSource();
                URI basePath = source == null ? null : source.toUri();
                Optional<Boolean> userInput = dialogs().confirmLoadAutosaveFile(file);
                if (userInput.isPresent() && userInput.get())
                {
                    boolean loaded;
                    try
                    {
                        loaded = loadFile(DocumentResource.of(file), "Autosave file loaded", basePath) == null;
                    }
                    catch (FileNotFoundException ex)
                    {
                        loaded = false;
                    }
                    if (!loaded)
                    {
                        if (dialogs().confirmRemoveAutosaveFile())
                        {
                            file.delete();
                            PROPERTIES_STORE.clearProperty(AUTOSAVE_SOURCE_KEY);
                        }
                        return;
                    }
                    if (source != null)
                    {
                        setCurrentFile(source);
                    }
                    setUnsavedChanges(true);
                    file.delete();
                    PROPERTIES_STORE.clearProperty(AUTOSAVE_SOURCE_KEY);
                }
                else if (userInput.isPresent() && !userInput.get())
                {
                    file.delete();
                    PROPERTIES_STORE.clearProperty(AUTOSAVE_SOURCE_KEY);
                }
            }
        }
        catch (IOException ioe)
        {
            // skip presenting user with autosave, but also do not delete file
        }
    }

    /**
     * Returns the directory used for autosave files.
     * @return directory used for autosave files
     */
    private static Path autosaveDirectory()
    {
        return Path.of(System.getProperty("java.io.tmpdir"), "ots");
    }

    /**
     * Returns the source file of the current autosave, used as base for relative includes.
     * @return source file of the current autosave, or {@code null} if unknown or invalid
     */
    private static Path autosaveSource()
    {
        String source = PROPERTIES_STORE.getProperty(AUTOSAVE_SOURCE_KEY);
        if (source == null || source.isBlank())
        {
            return null;
        }
        try
        {
            return Path.of(source).normalize().toAbsolutePath();
        }
        catch (InvalidPathException exception)
        {
            return null;
        }
    }

    /**
     * Asks for confirmation to discard unsaved changes, if any, and initializes the tree.
     */
    private void newFile()
    {
        if (!this.unsavedChanges || dialogs().confirmDiscardChanges())
        {
            try
            {
                this.undo.setIgnoreChanges(true);
                this.lastPath = null;
                initializeTree();
                this.undo.clear();
            }
            catch (IOException exception)
            {
                dialogs().notification("Unable to reload schema.");
            }
        }
    }

    /**
     * Initializes the tree based on the XSD schema.
     * @throws IOException when a resource can not be loaded.
     */
    private void initializeTree() throws IOException
    {
        this.scenario.removeAllItems();
        this.scenario.addItem(new ScenarioWrapper(null));
        setDefaultProperties();
        this.selectionModel.clearSelection();
        this.attributesTable.getSelectionModel().clearSelection();

        XsdTreeTableModel treeModel = (XsdTreeTableModel) this.treeTable.getTree().getModel();
        treeModel.reinitialize(this.xsdDocument, this.evalWrapper, this.worker);

        final XsdTreeNodeRoot root = treeModel.getDataRoot();
        if (root != null)
        {
            root.addAllNodesListener(this.highlightValidityListener, XsdTreeNode.ACTIVATION_CHANGED);
            root.addAllNodesListener(this.highlightValidityListener, XsdTreeNodeRoot.NODE_REMOVED);
            root.addAllNodesListener(this.highlightValidityListener, XsdTreeNode.OPTION_CHANGED);
        }
        if (this.changesListener != null)
        {
            this.changesListener.destroy();
        }
        this.changesListener = new ChangesListener(this, root, this.scenario);
        fireEvent(NEW_FILE, root);

        setUnsavedChanges(false);
        if (this.autosave != null)
        {
            this.autosave.shutdown();
        }
        this.autosave = Executors.newSingleThreadScheduledExecutor((runnable) -> new Thread(runnable, "autosave-scheduler"));
        long autisaveMs = PROPERTIES_STORE.getInteger(AUTOSAVE_MS_KEY);
        long request = this.autosaveRequest.incrementAndGet();
        this.autosave.scheduleAtFixedRate(() ->
        {
            if (request != this.autosaveRequest.get())
            {
                return; // superseded
            }
            try
            {
                // Run on the worker, which also runs file loading, so that autosave never reads the data structure while it is
                // being built on that thread.
                this.worker.scheduleWork(() ->
                {
                    if (request != this.autosaveRequest.get() || this.worker.modalBulk)
                    {
                        return; // superseded, or the data structure is being built on another thread
                    }
                    OtsEditor.this.autosave(root);
                });
            }
            catch (RuntimeException exception)
            {
                // worker has been shut down
            }
        }, autisaveMs, autisaveMs, TimeUnit.MILLISECONDS);
    }

    /**
     * Configures the tree table once. It is reused across file/schema reloads; only the model root is replaced.
     * @throws IOException when a resource can not be loaded
     */
    private void setupTreeTable() throws IOException
    {
        this.treeTable.getSelectionModel().setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.actions.setTreeTable(this.treeTable);
        this.treeTable.putClientProperty("terminateEditOnFocusLost", true);
        this.treeTable.setDefaultRenderer(String.class, new StringCellRenderer(this.treeTable));
        DefaultCellEditor editor = (DefaultCellEditor) this.treeTable.getDefaultEditor(String.class);
        editor.setClickCountToStart(1);
        largeTextHomeEnd(editor);
        XsdTreeTableModel.applyColumnWidth(this.treeTable);
        // sets custom icon and appends the choice icon for choice nodes
        this.treeTable.getTree().setCellRenderer(new XsdTreeCellRenderer(this));
        this.treeTable.addMouseListener(new MouseAdapter()
        {
            // this listener forwards the mouse event so something can respond to ctrl or shift, and not only selection itself
            @Override
            public void mousePressed(final MouseEvent e)
            {
                XsdTreeNode node = getTreeNodeAtPoint(e.getPoint());
                // if attributesTable is editing Swing sees this as a stop-editing event; selection in table will not change
                if (node != null && !OtsEditor.this.attributesTable.isEditing())
                {
                    fireEvent(MOUSE_EVENT, new Object[] {node, e});
                }
            }
        });
        this.treeTable.getTree().addTreeExpansionListener(new TreeExpansionListener()
        {
            @Override
            public void treeExpanded(final TreeExpansionEvent event)
            {
                boolean filterActive = OtsEditor.this.treeTable.getTree().getModel() instanceof XsdTreeTableModel model
                        && model.isFilterActive();
                if (!OtsEditor.this.suppressExpansionStateUpdates && !filterActive)
                {
                    ((XsdTreeNode) event.getPath().getLastPathComponent()).expanded = true;
                }
            }

            @Override
            public void treeCollapsed(final TreeExpansionEvent event)
            {
                boolean filterActive = OtsEditor.this.treeTable.getTree().getModel() instanceof XsdTreeTableModel model
                        && model.isFilterActive();
                if (!OtsEditor.this.suppressExpansionStateUpdates && !filterActive)
                {
                    ((XsdTreeNode) event.getPath().getLastPathComponent()).expanded = false;
                }
            }
        });

        // this listener changes Id or node Value for each key being pressed
        // this listener starts a new undo event when the editor gets focus on the JTreeTable
        // this listener may cause new undo actions when cells are navigated using the keyboard
        new XsdTreeEditorListener(this, this.treeTable);

        // translates tree UI events into canonical selection-model updates
        // this listener will make sure no choice pop-up is presented by a left-click on expand/collapse, even for a choice node
        // this listener makes sure that a choice pop-up can be presented again after a left-click on an expansion/collapse node
        // it also shows the tooltip in tree nodes
        // this listener opens the attributes of a node, and presents the pop-up for a choice or for addition/deletion of nodes
        new XsdTreeListener(this, this.treeTable, this.attributesTable);

        // listener to keyboard shortcuts and key events that should start (i.e. end previous) undo actions
        new XsdTreeKeyListener(this, this.treeTable);
    }

    /**
     * Overrides generic behavior in the editor JTextField to avoid possible O(n^2) behavior with multi-line text.
     * @param editor editor
     */
    private static void largeTextHomeEnd(final DefaultCellEditor editor)
    {
        JTextField textField = (JTextField) editor.getComponent();
        ActionMap am = textField.getActionMap();
        am.put(DefaultEditorKit.endLineAction, new AbstractAction()
        {
            @Override
            public void actionPerformed(final ActionEvent e)
            {
                textField.setCaretPosition(textField.getDocument().getLength());
            }
        });
        am.put(DefaultEditorKit.selectionEndLineAction, new AbstractAction()
        {
            @Override
            public void actionPerformed(final ActionEvent e)
            {
                textField.moveCaretPosition(textField.getDocument().getLength());
            }
        });
        am.put(DefaultEditorKit.beginLineAction, new AbstractAction()
        {
            @Override
            public void actionPerformed(final ActionEvent e)
            {
                textField.setCaretPosition(0);
            }
        });
        am.put(DefaultEditorKit.selectionBeginLineAction, new AbstractAction()
        {
            @Override
            public void actionPerformed(final ActionEvent e)
            {
                textField.moveCaretPosition(0);
            }
        });
    }

    /**
     * Auto-save current state.
     * @param root root node
     */
    private void autosave(final XsdTreeNodeRoot root)
    {
        if (OtsEditor.this.unsavedChanges)
        {
            setStatusLabel("Autosaving...");
            Path dir = autosaveDirectory();
            try
            {
                Files.createDirectories(dir);
            }
            catch (IOException exception)
            {
                return;
            }
            String name = this.lastPath == null ? "autosave.xml" : "autosave_" + this.lastPath.getFileName();
            File file = dir.resolve(name).toFile();
            if (save(file, root, false))
            {
                PROPERTIES_STORE.setProperty(AUTOSAVE_SOURCE_KEY, this.lastPath == null ? "" : this.lastPath.toString());
                file.deleteOnExit();
                setStatusLabel("Autosaved");
            }
            else
            {
                setStatusLabel("Autosave failed");
            }
        }
    }

    /**
     * Sets the default properties.
     */
    void setDefaultProperties()
    {
        this.properties.clear();
        this.properties.add("xmlns:ots");
        this.properties.add("http://www.opentrafficsim.org/ots");
        this.properties.add("xmlns:xi");
        this.properties.add("http://www.w3.org/2001/XInclude");
        this.properties.add("xmlns:xsi");
        this.properties.add("http://www.w3.org/2001/XMLSchema-instance");
        this.properties.add("xsi:schemaLocation");
        this.properties.add(null);
    }

    /**
     * Creates a new undo action as the selection is changed in the tree table, editing is stopped, or focus is gained/lost.
     */
    public void startUndoActionOnTreeTable()
    {
        // allow selection to update after any events triggering this
        // EdtQueue.invokeLater(() ->
        // {
        XsdTreeNode node = (XsdTreeNode) this.treeTable.getValueAt(this.treeTable.getSelectedRow(),
                this.treeTable.convertColumnIndexToView(XsdTreeTableModel.TREE_COLUMN)); // columns may have been moved
        int col = this.treeTable.convertColumnIndexToModel(this.treeTable.getSelectedColumn());
        if (col == XsdTreeTableModel.ID_COLUMN)
        {
            this.undo.startAction(ActionType.ID_CHANGE, node, null);
        }
        else if (col == XsdTreeTableModel.VALUE_COLUMN)
        {
            this.undo.startAction(ActionType.VALUE_CHANGE, node, null);
        }
        // });
    }

    /**
     * Returns the XsdTreeNode of the row under the given point (from a mouse or key event).
     * @param point point (from an event)
     * @return the XsdTreeNode of the row under the given point
     */
    public XsdTreeNode getTreeNodeAtPoint(final Point point)
    {
        int row = this.treeTable.rowAtPoint(point);
        int col = this.treeTable.convertColumnIndexToView(XsdTreeTableModel.TREE_COLUMN); // columns may have been moved
        return (XsdTreeNode) this.treeTable.getValueAt(row, col);
    }

    /**
     * Sets a custom icon for nodes that comply to the path. The path may be an absolute path (e.g. "Ots.Network.Connector") or
     * a relative path (e.g. ".Node").
     * @param path path.
     * @param icon image icon.
     */
    public void setCustomIcon(final String path, final Icon icon)
    {
        this.customIcons.put(path, icon);
    }

    /**
     * Obtains a custom icon for the path.
     * @param path node path.
     * @return custom icon, empty if there is no custom icon specified for the path.
     */
    public Optional<Icon> getCustomIcon(final String path)
    {
        Icon icon = this.customIcons.get(path);
        if (icon != null)
        {
            return Optional.of(icon);
        }
        for (Entry<String, Icon> entry : this.customIcons.entrySet())
        {
            if (path.endsWith(entry.getKey()))
            {
                return Optional.of(entry.getValue());
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the node that is the currently selected choice.
     * @return node that is the currently selected choice.
     */
    public XsdTreeNode getChoiceNode()
    {
        return this.choiceNode;
    }

    /**
     * Sets the node that is the currently selected choice.
     * @param choiceNode node that is the currently selected choice.
     */
    public void setChoiceNode(final XsdTreeNode choiceNode)
    {
        this.choiceNode = choiceNode;
    }

    /**
     * Sets whether the choice menu may appear.
     * @param mayPresentChoice whether the choice menu may appear
     */
    public void setMayPresentChoice(final boolean mayPresentChoice)
    {
        this.mayPresentChoice = mayPresentChoice;
    }

    /**
     * Returns whether a choice may be presented.
     * @return whether a choice may be presented.
     */
    public boolean mayPresentChoice()
    {
        return this.mayPresentChoice;
    }

    @Override
    public EventListenerMap getEventListenerMap()
    {
        return this.listenerMap;
    }

    /**
     * Adds a tab to the main window.
     * @param name name of the tab.
     * @param icon icon for the tab, may be {@code null}.
     * @param component component that will fill the tab.
     * @param tip tool-tip for the tab, may be {@code null}.
     */
    public void addTab(final String name, final Icon icon, final Component component, final String tip)
    {
        this.visualizationPane.addTab(name, icon, component, tip);
    }

    /**
     * Returns the component of the tab with given name.
     * @param name name of the tab.
     * @return component of the tab with given name or empty if no such tab
     */
    public Optional<Component> getTab(final String name)
    {
        for (int index = 0; index < this.visualizationPane.getTabCount(); index++)
        {
            if (this.visualizationPane.getTitleAt(index).equals(name))
            {
                return Optional.of(this.visualizationPane.getComponentAt(index));
            }
        }
        return Optional.empty();
    }

    /**
     * Place focus on the tab with given name.
     * @param name name of the tab.
     */
    public void focusTab(final String name)
    {
        for (int index = 0; index < this.visualizationPane.getTabCount(); index++)
        {
            if (this.visualizationPane.getTitleAt(index).equals(name))
            {
                this.visualizationPane.setSelectedIndex(index);
            }
        }
    }

    /**
     * Returns whether the tab with given name is currently selected.
     * @param name name of the tab.
     * @return whether the tab with given name is currently selected.
     */
    public boolean isFocusedTab(final String name)
    {
        for (int index = 0; index < this.visualizationPane.getTabCount(); index++)
        {
            if (this.visualizationPane.getTitleAt(index).equals(name))
            {
                return this.visualizationPane.getSelectedIndex() == index;
            }
        }
        return false;
    }

    /**
     * Registers an action that is invoked when the given tab loses focus. The action is invoked before any other tab change
     * handling, independent of the order in which tabs were added.
     * @param tabName name of the tab.
     * @param action action to invoke.
     */
    public void addTabReleaseAction(final String tabName, final Runnable action)
    {
        this.tabReleaseActions.computeIfAbsent(tabName, (n) -> new ArrayList<>()).add(action);
    }

    /**
     * Registers an action that is invoked when the given tab is selected. The action is invoked after release actions for the
     * previous tab and before any other tab change handling.
     * @param tabName name of the tab.
     * @param action action to invoke.
     */
    public void addTabSelectAction(final String tabName, final Runnable action)
    {
        this.tabSelectActions.computeIfAbsent(tabName, (n) -> new ArrayList<>()).add(action);
    }

    /**
     * Runs the given tab actions.
     * @param acts actions, may be {@code null}.
     */
    private void runTabActions(final List<Runnable> acts)
    {
        if (acts != null)
        {
            for (Runnable action : new ArrayList<>(acts)) // an action may register another action
            {
                action.run();
            }
        }
    }

    /**
     * Return utility for dialogs.
     * @return utility for dialogs
     */
    public Dialogs dialogs()
    {
        return this.dialogs;
    }

    /**
     * Places a popup with value options under the cell that is being clicked in a table (tree or attributes). The popup will
     * show items relevant to what is being typed in the cell. The maximum number of items shown is limited to the
     * {@code max_dropdown_items} app property.
     * @param allOptions list of all options, will be filtered when typing
     * @param table table, will be either the tree table or the attributes table
     * @param action action to perform based on the option in the popup that was selected
     * @param currentValue current value
     */
    public void valueOptionsPopup(final List<String> allOptions, final JTable table, final Consumer<String> action,
            final String currentValue)
    {
        // remove any previous listening
        if (this.fieldListener != null)
        {
            this.fieldListener.remove();
        }

        // initially no filtering on current value; this allows a quick reset to possible values
        List<String> options = filterOptions(allOptions, null);
        if (options.isEmpty())
        {
            return;
        }
        this.dropdownIndent = 0;
        this.dropdownOptions = options;

        // create pop-up
        JPopupMenu popup = new JPopupMenu();
        int index = 0;
        boolean includeRemove = currentValue != null && !currentValue.isEmpty();
        int maxDropdown = PROPERTIES_STORE.getInteger(MAX_DROPDOWN_ITEMS_KEY) - (includeRemove ? 1 : 0);
        for (String option : this.dropdownOptions)
        {
            JMenuItem item = new JMenuItem(option);
            item.setName(option);
            item.setVisible(index++ < maxDropdown);
            item.addActionListener(new PopupValueSelectedListener(option, table, action));
            item.setFont(table.getFont());
            popup.add(item);
        }
        if (includeRemove)
        {
            JMenuItem item = new JMenuItem(PopupValueSelectedListener.REMOVE_OPTION);
            item.setName(PopupValueSelectedListener.REMOVE_OPTION);
            item.setVisible(true);
            item.addActionListener(new PopupValueSelectedListener(PopupValueSelectedListener.REMOVE_OPTION, table, action));
            item.setFont(table.getFont());
            popup.add(new JPopupMenu.Separator());
            item.setIcon(PopupValueSelectedListener.REMOVE_ICON);
            popup.add(item);
        }
        JTextField field = (JTextField) ((DefaultCellEditor) table.getDefaultEditor(String.class)).getComponent();
        showOptionsInScope(popup, includeRemove, getPattern(currentValue));

        // scrolling
        popup.addMouseWheelListener(new MouseWheelListener()
        {
            @Override
            public void mouseWheelMoved(final MouseWheelEvent e)
            {
                OtsEditor.this.dropdownIndent += e.getUnitsToScroll();
                OtsEditor.this.dropdownIndent = OtsEditor.this.dropdownIndent < 0 ? 0 : OtsEditor.this.dropdownIndent;
                int maxIndent = OtsEditor.this.dropdownOptions.size() - maxDropdown - 1;
                if (maxIndent > 0)
                {
                    OtsEditor.this.dropdownIndent =
                            OtsEditor.this.dropdownIndent > maxIndent ? maxIndent : OtsEditor.this.dropdownIndent;
                    showOptionsInScope(popup, includeRemove, getPattern(field.getText()));
                    popup.pack();
                    popup.setVisible(true);
                    field.requestFocus();
                }
            }
        });

        // typing
        DocumentListener documentListener = Actions.documentListener(() ->
        {
            if (!table.isEditing())
            {
                // the pop-up should not be made visible if the editor is in a non-editing transient mode
                return;
            }
            OtsEditor.this.dropdownIndent = 0;
            Pattern pattern = getPattern(field.getText());
            OtsEditor.this.dropdownOptions = filterOptions(allOptions, pattern);
            boolean anyVisible = showOptionsInScope(popup, includeRemove, pattern);
            if (!anyVisible)
            {
                popup.setVisible(false);
                field.requestFocus();
                return;
            }
            popup.pack();
            popup.setVisible(true);
            Rectangle rectangle = field.getBounds();
            placePopup(popup, rectangle, table);
            field.requestFocus();
        });
        this.fieldListener = new FieldListener(documentListener, popup, field);

        // place the pop-up
        EdtQueue.invokeLater(() ->
        {
            Rectangle rectangle = field.getBounds();
            if (rectangle.getWidth() == 0 || rectangle.getHeight() == 0)
            {
                /*
                 * First time requesting a pop-up on this table while user was editing in the other table. State of the field is
                 * not correct so we don't know where to place the pop-up. Should rarely happen, let's suppress pop-up.
                 */
                return;
            }
            table.setComponentPopupMenu(popup);
            popup.setMinimumSize(popup.getSize());
            popup.pack();
            popup.setInvoker(table);
            popup.setVisible(true);
            field.requestFocus();
            placePopup(popup, rectangle, table);
        });

        // prepare removal
        preparePopupRemoval(popup, table);
    }

    /**
     * Adds a listener to a pop-up to remove the pop-up from the component when the pop-up becomes invisible. This makes sure
     * that a right-click on another location that should show a different pop-up, is not overruled by the pop-up of a previous
     * click.
     * @param popup pop-up menu
     * @param table component from which the menu will be removed
     */
    public void preparePopupRemoval(final JPopupMenu popup, final JTable table)
    {
        popup.addPopupMenuListener(new PopupMenuListener()
        {
            @Override
            public void popupMenuWillBecomeVisible(final PopupMenuEvent e)
            {
            }

            @Override
            public void popupMenuWillBecomeInvisible(final PopupMenuEvent e)
            {
                OtsEditor.this.choiceNode = null;
                table.setComponentPopupMenu(null);
            }

            @Override
            public void popupMenuCanceled(final PopupMenuEvent e)
            {
            }
        });
    }

    /**
     * Returns a matching pattern based on the current value of the field.
     * @param currentValue current value
     * @return matching pattern based on the current value of the field
     */
    private Pattern getPattern(final String currentValue)
    {
        return currentValue == null || currentValue.isBlank() ? null
                : Pattern.compile(Pattern.quote(currentValue), Pattern.CASE_INSENSITIVE);
    }

    /**
     * Filter options for pop-up, leaving only those that match the pattern.
     * @param options options to filter
     * @param pattern pattern to find
     * @return filtered options.
     */
    private static List<String> filterOptions(final List<String> options, final Pattern pattern)
    {
        return options.stream().filter((val) -> pattern == null || pattern.matcher(val).find()).distinct().sorted()
                .collect(Collectors.toList());
    }

    /**
     * Updates the options that are shown within a pop-up menu based on an indent from scrolling, highlight anything that
     * matches the pattern, and set scroll icon when appropriate.
     * @param popup pop-up menu
     * @param includeRemove whether to include a remove option
     * @param pattern pattern to highlight
     * @return whether at least one item is visible
     */
    private boolean showOptionsInScope(final JPopupMenu popup, final boolean includeRemove, final Pattern pattern)
    {
        int optionIndex = 0;
        int maxDropdown = PROPERTIES_STORE.getInteger(MAX_DROPDOWN_ITEMS_KEY) - (includeRemove ? 1 : 0);
        JMenuItem first = null;
        JMenuItem last = null;
        boolean anyAbove = false;
        boolean anyBelow = false;

        // set components visible depending on their index in the full list and the current indent
        for (Component component : popup.getComponents())
        {
            if (component instanceof JMenuItem item)
            {
                if (includeRemove && PopupValueSelectedListener.REMOVE_OPTION.equals(item.getName()))
                {
                    // ignore the remove item
                    continue;
                }
                if (pattern != null)
                {
                    // match pattern, make it HTML safe, and but it between bold tags
                    Matcher matcher = pattern.matcher(item.getName());
                    StringBuffer stringBuffer = new StringBuffer();
                    while (matcher.find())
                    {
                        matcher.appendReplacement(stringBuffer, "<b>" + matcher.group().replace("&", "&amp;")
                                .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;") + "</b>");
                    }
                    matcher.appendTail(stringBuffer);
                    if (stringBuffer.length() > 0)
                    {
                        item.setText("<html>" + stringBuffer.toString() + "</html>");
                    }
                    else
                    {
                        item.setText(item.getName());
                    }
                }
                else
                {
                    item.setText(item.getName());
                }
                int index = this.dropdownOptions.indexOf(item.getName());
                boolean isAbove = index < this.dropdownIndent;
                boolean isBelow = optionIndex > maxDropdown;
                boolean visible = (!isAbove && !isBelow);
                anyAbove |= (isAbove && index >= 0);
                anyBelow |= (isBelow && index >= 0);
                item.setVisible(visible);
                if (visible)
                {
                    if (first == null)
                    {
                        first = item;
                    }
                    // last before possible remove option
                    item.setIcon(null);
                    last = item;
                    optionIndex++;
                }
            }
            else
            {
                // JPopupMenu.Separator above remove option
                component.setVisible(includeRemove);
            }
        }

        // set icons on first and last item that we added, if there are items above or below
        if (anyAbove)
        {
            first.setIcon(PopupValueSelectedListener.UP_ICON);
            if (!anyBelow)
            {
                last.setIcon(PopupValueSelectedListener.EDGE_ICON);
            }
        }
        if (anyBelow)
        {
            last.setIcon(PopupValueSelectedListener.DOWN_ICON);
            if (!anyAbove)
            {
                first.setIcon(PopupValueSelectedListener.EDGE_ICON);
            }
        }
        return optionIndex > 0;
    }

    /**
     * Places a pop-up either below or above a given rectangle, based on surrounding space in the window.
     * @param popup pop-up
     * @param rectangle rectangle of cell being edited, relative to the parent component
     * @param parent component containing the cell
     */
    private void placePopup(final JPopupMenu popup, final Rectangle rectangle, final JComponent parent)
    {
        Point pAttributes = parent.getLocationOnScreen();
        // cannot use screen size in case of multiple monitors, so we keep the pop-up on the JFrame rather than the window
        Dimension windowSize = OtsEditor.this.getSize();
        Point pWindow = OtsEditor.this.getLocationOnScreen();
        if (pAttributes.y + (int) rectangle.getMaxY() + popup.getBounds().getHeight() > windowSize.height + pWindow.y - 1)
        {
            // above
            popup.setLocation(pAttributes.x + (int) rectangle.getMinX(),
                    pAttributes.y + (int) rectangle.getMinY() - 1 - (int) popup.getBounds().getHeight());
        }
        else
        {
            // below
            popup.setLocation(pAttributes.x + (int) rectangle.getMinX(), pAttributes.y + (int) rectangle.getMaxY() - 1);
        }
    }

    /**
     * Asks for confirmation to discard unsaved changes, if any, and show a dialog to open a file.
     */
    void openFile()
    {
        if (this.unsavedChanges && !dialogs().confirmDiscardChanges())
        {
            return;
        }
        FileDialog fileDialog = new FileDialog(this, "Open XML", FileDialog.LOAD);
        if (this.lastPath != null && this.lastPath.getParent() != null)
        {
            try
            {
                fileDialog.setDirectory(this.lastPath.getParent().toString());
            }
            catch (RuntimeException exception)
            {
                // fall back to the platform default directory
            }
        }
        fileDialog.setFilenameFilter((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".xml"));
        fileDialog.setVisible(true);
        Path path = resolveDialogPath(fileDialog);
        if (path == null)
        {
            return;
        }
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xml"))
        {
            dialogs().notification("Only XML files can be opened.", "Unable to open file");
            return;
        }
        if (!Files.isRegularFile(path) || !Files.isReadable(path))
        {
            dialogs().notification("The file cannot be read.", "Unable to open file");
            return;
        }
        String message = loadFile(path.toFile(), "File loaded");
        if (message == null)
        {
            setCurrentFile(path);
        }
        else
        {
            dialogs().notification(message, "Unable to open file");
        }
    }

    /**
     * Resolves the path selected in a file dialog. Deals with a missing directory and invalid path strings.
     * @param fileDialog file dialog from which a file was selected
     * @return selected, normalized and absolute path, or {@code null} if no file was selected or the path is invalid
     */
    private Path resolveDialogPath(final FileDialog fileDialog)
    {
        String fileName = fileDialog.getFile();
        if (fileName == null)
        {
            return null;
        }
        try
        {
            String directory = fileDialog.getDirectory();
            Path path = directory == null || directory.isBlank() ? Path.of(fileName) : Path.of(directory).resolve(fileName);
            return path.normalize().toAbsolutePath();
        }
        catch (InvalidPathException exception)
        {
            dialogs().notification("Invalid file path.", "Invalid path");
            return null;
        }
    }

    /**
     * Sets the file that is currently open, and updates the window title.
     * @param path file that is currently open
     */
    private void setCurrentFile(final Path path)
    {
        this.lastPath = path.normalize().toAbsolutePath();
        setUnsavedChanges(this.unsavedChanges);
    }

    /**
     * Whether to ignore changes during bulk work.
     * @return whether to ignore changes during bulk work
     */
    public boolean ignoreChanges()
    {
        return this.worker.bulkWork();
    }

    /**
     * Returns whether modal bulk work is currently being done on a background thread. If so, the data structure is being built
     * and may only be accessed by the bulk thread. Code that is notified of node changes from that thread, or that is invoked
     * on the EDT meanwhile, should not read or write nodes or Swing components, and can rely on {@link Worker#finishModalBulk}
     * to bring the editor up to date.
     * @return whether modal bulk work is currently being done on a background thread
     */
    public boolean isModalBulk()
    {
        return this.worker.modalBulk;
    }

    /**
     * Load file. On success it is stored in recent files, and the document URI is used as base for relative includes.
     * @param file file to load
     * @param postLoadStatus status message in status bar to show after loading
     * @return message describing failure, or {@code null} on success
     */
    private String loadFile(final File file, final String postLoadStatus)
    {
        try
        {
            String message = loadFile(DocumentResource.of(file), postLoadStatus, file.toURI());
            if (message == null)
            {
                PROPERTIES_STORE.addToList(RECENT_FILES_KEY, file.toPath().normalize().toAbsolutePath().toString(),
                        PROPERTIES_STORE.getInteger(MAX_RECENT_FILES_KEY));
                updateRecentFileMenu();
            }
            return message;
        }
        catch (FileNotFoundException exception)
        {
            return "File not found.";
        }
    }

    /**
     * Load file. This file may come from a place in to which the file cannot be saved. Although includes are imported, no
     * directory is remembered from which the file came. The user will have to save any changes elsewhere, at which point
     * imports may no longer work. If includes use {@code builtin:}, such as {@code builtin:gtutypes} the editor will recognize
     * a default resource which can be imported if a file is not saved, or wherever it is saved.
     * <p>
     * This method should be called using {@link EdtQueue#invokeLater} to prevent concurrent modification of Swing.
     * @param resource resource
     * @throws IOException if the resource cannot be loaded
     */
    public void preLoadFile(final ResourceHandle resource) throws IOException
    {
        loadFile(new DocumentResource(resource.openStream(), resource.asUri().toString()), "", resource.asUri());
        this.lastPath = null;
        this.setUnsavedChanges(true);
    }

    /**
     * Load file.
     * @param documentResource document resource
     * @param postLoadStatus status message in status bar to show after loading
     * @param basePath base URI against which relative includes are resolved, typically the document URI
     * @return message describing failure, or {@code null} on success
     */
    private String loadFile(final DocumentResource documentResource, final String postLoadStatus, final URI basePath)
    {
        Document document;
        try
        {
            document = DocumentReader.open(documentResource);
        }
        catch (SAXException | IOException | ParserConfigurationException exception)
        {
            return "Exception during parsing."; // nothing has been changed yet
        }
        if (!document.hasChildNodes() || !"ots:Ots".equals(document.getFirstChild().getNodeName()))
        {
            String hint = document.hasChildNodes() && document.getFirstChild().getNodeName().startsWith("ots")
                    ? " Perhaps it is an include file." : "";
            return "The opened file is not an OTS file." + hint;
        }

        // Phase 1, on the EDT: prepare an empty tree and the editor state for a bulk load.
        this.undo.setIgnoreChanges(true);
        this.evalWrapper.setIgnoreEval(true);
        this.worker.startBulk();
        final XsdTreeTableModel model;
        try
        {
            initializeTree();
            loadRootProperties(document);
            // get the model after initializeTree(), as that creates a new one
            model = (XsdTreeTableModel) this.treeTable.getTree().getModel();
            model.getDataRoot().setBaseUri(basePath);
        }
        catch (IOException | RuntimeException exception)
        {
            exception.printStackTrace();
            this.worker.endBulk();
            this.evalWrapper.setIgnoreEval(false);
            this.undo.setIgnoreChanges(false);
            EdtQueue.invokeLater(() -> ((XsdTreeTableModel) this.treeTable.getTree().getModel()).refresh());
            return "Exception during parsing.";
        }

        // Phase 2, behind a modal dialog: build the data structure. The root runs this on a background thread, see
        // runModalBulk(work).
        final XsdTreeNodeRoot root = model.getDataRoot();
        boolean loaded = false;
        try
        {
            // modal bulk within a regular bulk to support phases 1 and 2 on and off EDT
            this.worker.runModalBulk(() ->
            {
                this.worker.addProgressTotal(document.getElementsByTagName("*").getLength());
                root.loadXmlNodes(document.getFirstChild());
            }, true);
            loaded = true;
        }
        catch (RuntimeException exception)
        {
            exception.printStackTrace(); // replace by logging
        }
        finally
        {
            // Stop ignoring changes before the evaluator notifies its listeners, so that keyref validation (and coupling) is
            // no longer suppressed when references re-resolve as a result of that notification.
            this.worker.endBulk();
            this.evalWrapper.setIgnoreEval(false);
        }

        // Phase 3, on the EDT: the data structure is complete (or abandoned).
        if (!loaded)
        {
            resetAfterFailedLoad();
            return "Exception during parsing.";
        }
        this.undo.clear();
        setUnsavedChanges(false);
        setStatusLabel(postLoadStatus);
        this.undo.updateButtons();
        this.navigation.clear();
        // knowing/changing the directory may change validation status through imports
        EdtQueue.invokeLater(() -> ((XsdTreeTableModel) this.treeTable.getTree().getModel()).refresh());
        return null;
    }

    /**
     * Layer UI that, while frozen, paints a snapshot of the view instead of the view itself. As {@code JLayer} is a painting
     * origin, this also stops paints that are requested by the view's own children, and paints caused by the window system.
     */
    private static final class FreezeUI extends LayerUI<JTabbedPane>
    {
        /** Serialization version UID. */
        private static final long serialVersionUID = 20260607L;

        /** Whether the view is frozen. */
        private boolean frozen;

        /** Snapshot of the view at the time it was frozen, may be {@code null}. */
        private BufferedImage snapshot;

        /**
         * Freezes the view. Must be called on the EDT while nothing else modifies what the view shows.
         * @param view view to freeze
         */
        void freeze(final JComponent view)
        {
            this.snapshot = null;
            if (view.getWidth() > 0 && view.getHeight() > 0)
            {
                BufferedImage image = new BufferedImage(view.getWidth(), view.getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = image.createGraphics();
                try
                {
                    view.paint(graphics);
                    this.snapshot = image;
                }
                finally
                {
                    graphics.dispose();
                }
            }
            this.frozen = true;
        }

        /**
         * Unfreezes the view and repaints it. Must be called on the EDT.
         * @param layer layer holding this UI
         */
        void unfreeze(final JLayer<?> layer)
        {
            this.frozen = false;
            this.snapshot = null;
            layer.repaint();
        }

        @Override
        public void paint(final Graphics g, final JComponent c)
        {
            if (!this.frozen)
            {
                super.paint(g, c);
                return;
            }
            Graphics2D graphics = (Graphics2D) g.create();
            try
            {
                if (this.snapshot != null)
                {
                    graphics.drawImage(this.snapshot, 0, 0, null);
                }
                else
                {
                    graphics.setColor(c.getBackground());
                    graphics.fillRect(0, 0, c.getWidth(), c.getHeight());
                }
            }
            finally
            {
                graphics.dispose();
            }
        }
    }

    /**
     * Resets the editor to an empty tree after a load failed halfway. Otherwise the user might save the partially loaded tree
     * over the original file.
     */
    private void resetAfterFailedLoad()
    {
        this.worker.startBulk();
        try
        {
            initializeTree();
        }
        catch (IOException exception)
        {
            exception.printStackTrace(); // keep the existing tree; nothing more can be done
        }
        finally
        {
            this.worker.endBulk();
        }
        this.undo.clear();
        setUnsavedChanges(false);
        this.undo.updateButtons();
        this.navigation.clear();
    }

    /**
     * Loads main tag xml properties that are outside of XML OTS specification, so they can remain in a saved file.
     * @param document loaded document
     */
    private void loadRootProperties(final Document document)
    {
        NamedNodeMap attributes = document.getFirstChild().getAttributes();
        for (int i = 0; i < attributes.getLength(); i++)
        {
            if (this.properties.contains(attributes.item(i).getNodeName()))
            {
                int index = this.properties.indexOf(attributes.item(i).getNodeName());
                this.properties.set(index, attributes.item(i).getNodeName());
                this.properties.set(index + 1, attributes.item(i).getNodeValue());
            }
            else
            {
                this.properties.add(attributes.item(i).getNodeName());
                this.properties.add(attributes.item(i).getNodeValue());
            }
        }
    }

    /**
     * Saves the file if a file name is known, otherwise forwards to {@code saveFileAs()}.
     */
    private void saveFile()
    {
        XsdTreeNodeRoot root = ((XsdTreeTableModel) this.treeTable.getTree().getModel()).getDataRoot();
        if (this.lastPath == null)
        {
            saveFileAs(root, true);
            return;
        }
        if (save(this.lastPath.toFile(), root, true))
        {
            setUnsavedChanges(false);
            setStatusLabel("Saved");
        }
    }

    /**
     * Shows a dialog to define a file and saves in to it.
     * @param node root node of tree to save, can be a sub-tree of the full tree.
     * @param storeAsRecent whether to store the file under recent files
     */
    public void saveFileAs(final XsdTreeNode node, final boolean storeAsRecent)
    {
        FileDialog fileDialog = new FileDialog(this, "Save XML", FileDialog.SAVE);
        if (this.lastPath != null && this.lastPath.getParent() != null)
        {
            try
            {
                fileDialog.setDirectory(this.lastPath.getParent().toString());
            }
            catch (RuntimeException exception)
            {
                // fall back to the platform default directory
            }
        }
        fileDialog.setFile("*.xml");
        fileDialog.setVisible(true);
        Path path = resolveDialogPath(fileDialog);
        if (path == null)
        {
            return;
        }
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xml"))
        {
            path = path.resolveSibling(path.getFileName().toString() + ".xml");
        }
        if (!save(path.toFile(), node, storeAsRecent))
        {
            return;
        }
        if (node instanceof XsdTreeNodeRoot root)
        {
            this.undo.setIgnoreChanges(true);
            setCurrentFile(path);
            root.setBaseUri(path.toUri());
            invalidateAndRepaint();
            setUnsavedChanges(false);
            this.undo.setIgnoreChanges(false);
        }
        setStatusLabel("Saved");
    }

    /**
     * Performs the actual saving, either from {@code saveFile()}, {@code saveFileAs()} or for a temporary file for simulation.
     * @param file file to save.
     * @param root root node of tree to save, can be a sub-tree of the full tree.
     * @param storeAsRecent whether to store the file under recent files.
     * @return whether the file was successfully saved
     */
    private boolean save(final File file, final XsdTreeNode root, final boolean storeAsRecent)
    {
        try
        {
            DocumentBuilder docBuilder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document document = docBuilder.newDocument();
            /*
             * This omits the 'standalone="no"' in the XML declaration. The JDK transformer does not add a new line after the
             * declaration (https://bugs.openjdk.org/browse/JDK-8249867); XmlFormatter.format() takes care of that.
             */
            document.setXmlStandalone(true);
            root.saveXmlNodes(document, document);
            Element xmlRoot = (Element) document.getChildNodes().item(0);
            Set<String> nameSpaces = new LinkedHashSet<>();
            nameSpaces.add("xmlns");
            for (int i = 0; i < this.properties.size(); i = i + 2)
            {
                String prop = this.properties.get(i);
                String value = this.properties.get(i + 1);
                if (prop.startsWith("xmlns") && value != null && !value.isBlank())
                {
                    nameSpaces.add(prop.substring(6));
                }
            }
            for (int i = 0; i < this.properties.size(); i = i + 2)
            {
                String prop = this.properties.get(i);
                String value = this.properties.get(i + 1);
                int semi = prop.indexOf(":");
                String nameSpace = semi < 0 ? null : prop.substring(0, semi);
                if (!nameSpaces.contains(nameSpace) && value != null && !value.isBlank())
                {
                    dialogs().notification(
                            "Unable to save property " + prop + " as its namespace xmlns:" + nameSpace + " is not provided.",
                            "Unable to save property.");
                }
                else if (value != null && !value.isBlank())
                {
                    xmlRoot.setAttribute(prop, value);
                }
            }
            StringWriter stringWriter = new StringWriter();
            StreamResult result = new StreamResult(stringWriter);

            Transformer transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", Integer.toString(XmlFormatter.INDENT));
            transformer.transform(new DOMSource(document), result);

            Files.writeString(file.toPath(), XmlFormatter.format(stringWriter.toString()), StandardCharsets.UTF_8);
            if (storeAsRecent)
            {
                PROPERTIES_STORE.addToList(RECENT_FILES_KEY, file.toPath().normalize().toAbsolutePath().toString(),
                        PROPERTIES_STORE.getInteger(MAX_RECENT_FILES_KEY));
                updateRecentFileMenu();
            }
            return true;
        }
        catch (ParserConfigurationException | TransformerException | IOException exception)
        {
            dialogs().notification("Unable to save file.");
            return false;
        }
    }

    /**
     * Exits the system, but not before a confirmation on unsaved changes if there are unsaved changes.
     */
    private void exit()
    {
        if (!this.unsavedChanges || dialogs().confirmDiscardChanges())
        {
            System.exit(0);
        }
    }

    /**
     * Limits the length of a tooltip message. This is to prevent absurd tooltip texts based on really long patterns that should
     * be matched. Will return {@code null} if the input is {@code null}.
     * @param message tooltip message, may be {@code null}.
     * @return possibly shortened tooltip message.
     */
    public static String limitTooltip(final String message)
    {
        int maxTooltipLength = PROPERTIES_STORE.getInteger(MAX_TOOLTIP_LENGTH_KEY);
        if (message == null || message.length() < maxTooltipLength)
        {
            return message;
        }
        return message.substring(0, maxTooltipLength - 3) + "...";
    }

    /**
     * Adds an external listener to the cell editor of the attributes table.
     * @param listener listener to the cell editor of the attributes table.
     */
    public void addAttributeCellEditorListener(final CellEditorListener listener)
    {
        this.attributesTable.getDefaultEditor(String.class).addCellEditorListener(listener);
    }

    /**
     * Sets a node in the clipboard.
     * @param clipboard node to set in the clipboard.
     * @param cut whether the node was cut.
     */
    @SuppressWarnings("hiddenfield")
    public void setClipboard(final XsdTreeNode clipboard, final boolean cut)
    {
        this.clipboard = clipboard;
        this.cut = cut;
    }

    /**
     * Returns the clipboard node.
     * @return clipboard node.
     */
    public XsdTreeNode getClipboard()
    {
        return this.clipboard;
    }

    /**
     * Remove node that was cut. This can be called safely while not knowing the clipboard was cut.
     */
    public void removeClipboardWhenCut()
    {
        if (this.clipboard != null && this.cut)
        {
            if (this.clipboard.isRemovable())
            {
                this.clipboard.remove();
            }
            this.clipboard = null;
        }
    }

    /**
     * Returns the actions that can be performed on the editor.
     * @return node actions.
     */
    public Actions actions()
    {
        return this.actions;
    }

    @Override
    public boolean addListener(final EventListener listener, final EventType eventType)
    {
        return EventProducer.super.addListener(listener, eventType);
    }

    /**
     * Return a wrapper around an evaluator to evaluate expression values. This evaluator uses the input parameters of the
     * currently selected scenario.
     * @return evaluator to evaluate expression values.
     */
    public EvalWrapper getEval()
    {
        return this.evalWrapper;
    }

    /**
     * Sets the color of the tree column.
     * @param color color
     */
    public void setTreeColumnColor(final Color color)
    {
        this.treeTable.setBackground(color);
    }

    /**
     * Restores the selection to the given node if it is still visible in the current tree view.
     * @param node node to restore selection for
     * @param filterActive whether the search filter is active
     */
    private void restoreSelectionAfterFilterToggle(final XsdTreeNode node, final boolean filterActive)
    {
        Object rootNode = this.treeTable.getTree().getModel().getRoot();
        if (node == null || this.treeTable == null || !node.getPath().contains(rootNode))
        {
            return;
        }
        if (!filterActive)
        {
            show(node, null);
            return;
        }
        List<XsdTreeNode> nodePath = node.getPath();
        int rootIndex = nodePath.indexOf(rootNode);
        TreePath path = new TreePath(nodePath.subList(rootIndex, nodePath.size()).toArray());
        if (this.treeTable.getTree().isVisible(path))
        {
            this.treeTable.getTree().setSelectionPath(path);
        }
    }

    /**
     * Returns whether expansion-state updates are currently suppressed for programmatic restoration.
     * @return whether expansion-state updates are currently suppressed for programmatic restoration
     */
    public boolean isSuppressingExpansionStateUpdates()
    {
        return this.suppressExpansionStateUpdates;
    }

    @Override
    public void setAppearance(final Appearance appearance)
    {
        super.setAppearance(appearance);
        // these components are hidden from the Swing structure
        if (this.treeTable != null)
        {
            changeFont((Component) this.treeTable.getTree().getCellRenderer(), appearance.getFont());
            changeFontSize((Component) this.treeTable.getTree().getCellRenderer());
        }
    }

    /**
     * Worker for bulk work, either in background (modal) or not.
     */
    public class Worker
    {
        /** Worker for off-EDT calculation work. */
        private final ExecutorService worker = Executors.newSingleThreadExecutor();

        /** Thread that is currently running bulk work for a {@code ModalBulkRunner}, {@code null} if none. */
        private volatile Thread modalBulkThread;

        /**
         * Number of bulks works in progress. Bulk works nest, e.g. an include file that is loaded within the loading of a file,
         * and are started and ended on different threads while loading, hence atomic.
         */
        private final AtomicInteger bulkWorks = new AtomicInteger();

        /**
         * Whether modal bulk work is being done on a background thread behind a modal dialog. While set, the EDT may not read
         * the data structure, so callbacks that would do so are skipped; {@link #finishModalBulk} reconciles everything once
         * the bulk work is complete.
         */
        private volatile boolean modalBulk = false;

        /** Number of XML elements loaded in the current modal bulk operation. */
        private final AtomicLong progressDone = new AtomicLong();

        /** Total work. */
        private volatile ProgressTotal progressTotal = new ProgressTotal(0, 0);

        /** Synchronization lock on scale. */
        private final Object scaleLock = new Object();

        /** Whether progress is being tracked for the current modal bulk operation. */
        private volatile boolean progressActive = false;

        /**
         * Performs runnable in the supporting worker thread. This worker is not allowed to change the data structure or touch
         * Swing outside of it being scheduled on the EDT via {@link EdtQueue#invokeLater}. This may be useful for computations
         * that update a UI element but may take some time. The result can then be set on the UI element in a runnable passed to
         * {@link EdtQueue#invokeLater}.
         * @param runnable runnable work
         */
        public void scheduleWork(final Runnable runnable)
        {
            this.worker.submit(runnable);
        }

        /**
         * Returns whether changes can currently be ignored.
         * @return whether changes can currently be ignored
         */
        public boolean bulkWork()
        {
            return this.bulkWorks.get() > 0;
        }

        /**
         * Starts tracking progress for a modal bulk operation. This resets the progress to zero, after which work done is
         * reported with {@link #addProgressTotal(long)} and {@link #progress()}.
         */
        private void startProgress()
        {
            this.progressDone.set(0);
            this.progressTotal = new ProgressTotal(0, 0);
            this.progressActive = true;
        }

        /**
         * Stops tracking progress for a modal bulk operation.
         */
        private void stopProgress()
        {
            this.progressActive = false;
        }

        /**
         * Adds to the total number of progress to reach. This should be called at the start of a modal bulk action with
         * progress bar. It may also be called during the progress when additional work is encountered. The progress bar will
         * never drop, and hence may stay at a particular value for some time.
         * @param count number of XML elements to add
         */
        public void addProgressTotal(final long count)
        {
            if (this.progressActive)
            {
                synchronized (this.scaleLock)
                {
                    ProgressTotal s = this.progressTotal;
                    if (s.total() == 0)
                    {
                        this.progressTotal = new ProgressTotal(s.offset(), count);
                    }
                    else
                    {
                        long done = this.progressDone.get();
                        long effectiveDone = done + s.offset();
                        long remaining = count + s.total() - effectiveDone;
                        double progress = Math.min(1.0, effectiveDone / (double) s.total());
                        long newEffectiveDone = (long) Math.ceil(progress * remaining / (1.0 - progress));
                        this.progressTotal = new ProgressTotal(newEffectiveDone - done, newEffectiveDone + remaining);
                    }
                }
            }
        }

        /**
         * Adds a count of 1 to the progress.
         */
        void progress()
        {
            if (this.progressActive)
            {
                this.progressDone.incrementAndGet();
            }
        }

        /**
         * Returns the progress of the current modal bulk operation, as a fraction from 0 to 1.
         * @return progress from 0 to 1, or -1 if no progress is being tracked
         */
        public double getProgress()
        {
            if (!this.progressActive)
            {
                return -1.0;
            }
            ProgressTotal s = this.progressTotal;
            long done = this.progressDone.get();
            if (s.total() == 0)
            {
                return 0.0;
            }
            return Math.min(1.0, (done + s.offset()) / (double) s.total());
        }

        /**
         * Runs bulk work that modifies the data structure, such as loading a file or an include file, on a background thread
         * behind a modal dialog. Must be called on the EDT. This is the single coordinator of modal bulk work: it holds EDT
         * work while the data structure is being built (see {@link EdtQueue}), freezes the visualization, puts the tree model
         * in modal bulk state, runs the work behind a modal dialog (see {@link Dialogs}), and hands the data structure back
         * afterwards. The tree model presents an empty tree and ignores events until the work is done, the editor callbacks
         * that read nodes are skipped, work that listeners post to the EDT is held (see {@link EdtQueue}), and the
         * visualization is frozen. The EDT only paints the dialog, and what it runs meanwhile does not reach the data
         * structure.
         * @param work work to run on a background thread, must not touch Swing
         * @param progressBar whether to show progress bar
         */
        public void runModalBulk(final Runnable work, final boolean progressBar)
        {
            boolean isModalBulkThread = this.modalBulkThread == Thread.currentThread();
            if (this.modalBulk && isModalBulkThread && !SwingUtilities.isEventDispatchThread())
            {
                // Nested work on background thread; perform it on invoking background thread.
                runBulk(work);
                return;
            }
            boolean otherModalBulkThread = this.modalBulkThread != null && !isModalBulkThread;
            if (otherModalBulkThread || (this.modalBulk && !SwingUtilities.isEventDispatchThread()))
            {
                // Another thread is already doing modal bulk work (or it is starting). Wait until that is done.
                EdtQueue.invokeLater(() -> runModalBulk(work, progressBar));
                return;
            }
            // EDT while modal bulk is active: not handled as modal work blocks Swing actions.

            this.modalBulk = true;
            final XsdTreeTableModel model = (XsdTreeTableModel) OtsEditor.this.treeTable.getTree().getModel();
            // Work that listeners post to the EDT while nodes are created (see EdtQueue) is held until the work is complete
            EdtQueue.hold();
            // The visualization is built from the nodes as they are created, and must not be painted meanwhile.
            OtsEditor.this.visualizationFreeze.freeze(OtsEditor.this.visualizationPane);
            model.startModalBulk();
            startBulk();
            startProgress();
            boolean completed = false;
            try
            {
                OtsEditor.this.dialogs.runModal(() ->
                {
                    this.modalBulkThread = Thread.currentThread();
                    try
                    {
                        work.run();
                    }
                    finally
                    {
                        this.modalBulkThread = null;
                    }
                }, () -> finishModalBulk(model), progressBar);
                completed = true;
            }
            finally
            {
                try
                {
                    finishModalBulk(model); // no-op if runModal already did so
                }
                finally
                {
                    // Held work runs after the current EDT task, i.e. on a finished tree, or is dropped if the work failed.
                    EdtQueue.release(completed);
                }
            }
        }

        /**
         * Hands the data structure back to the EDT after {@link #runModalBulk}, once the background thread is done. Calling
         * this when there is no bulk work in progress does nothing.
         * @param model tree table model that was put in modal bulk state
         */
        private void finishModalBulk(final XsdTreeTableModel model)
        {
            if (!this.modalBulk)
            {
                return;
            }
            try
            {
                // Queued before the model queues restoreSelection(), so that runs on an expanded tree.
                EdtQueue.invokeLater(() ->
                {
                    XsdTreeNode root = (XsdTreeNode) model.getRoot();
                    if (root != null)
                    {
                        restoreExpansion(root, new TreePath(root));
                    }
                });
                model.endModalBulk(); // queues restoreSelection()
                this.modalBulk = false; // unblock invalidateAndRepaint() before endBulk() triggers it
                endBulk(); // triggers invalidateAndRepaint()
            }
            finally
            {
                stopProgress();
                OtsEditor.this.visualizationFreeze.unfreeze(OtsEditor.this.visualizationLayer);
            }
        }

        /**
         * Runs work with changes and validation ignored, on the invoking thread. Use this for work that suppresses listening
         * but is not expected to take long enough to justify a modal dialog.
         * @param work work to run
         */
        public void runBulk(final Runnable work)
        {
            startBulk();
            try
            {
                work.run();
            }
            finally
            {
                endBulk();
            }
        }

        /**
         * Start a bulk during which changes may be ignored.
         */
        private void startBulk()
        {
            this.bulkWorks.incrementAndGet();
        }

        /**
         * End a bulk during which changes may be ignored.
         */
        private void endBulk()
        {
            this.bulkWorks.updateAndGet((n) -> Math.max(0, n - 1));
            invalidateAndRepaint();
        }

        /**
         * Immutable pair so offset and total are always read/published together. The offset functions to discount additional
         * work encountered during progress, in to the remainder of the progress reported. This slows down the progress
         * reported, rather than the value dropping or being held for a considerable time.
         * @param offset offset, which is added to the work done to scale in additional work
         * @param total total, which is already scaled to account for the offset
         */
        private record ProgressTotal(long offset, long total)
        {
        }
    }

}
