package org.opentrafficsim.editor.extensions.map;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.InputEvent;
import java.awt.event.MouseListener;
import java.awt.geom.Point2D;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.naming.NamingException;
import javax.swing.AbstractButton;
import javax.swing.Box;
import javax.swing.Box.Filler;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.ListCellRenderer;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.plaf.metal.MetalLookAndFeel;

import org.djutils.draw.bounds.Bounds2d;
import org.djutils.draw.point.Point2d;
import org.djutils.eval.Eval;
import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventListenerMap;
import org.djutils.event.EventProducer;
import org.djutils.event.EventType;
import org.djutils.event.LocalEventProducer;
import org.djutils.event.reference.ReferenceType;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.animation.data.util.IconUtil;
import org.opentrafficsim.animation.network.LinkAnimation;
import org.opentrafficsim.animation.network.LinkAnimation.LinkData;
import org.opentrafficsim.animation.network.NodeAnimation;
import org.opentrafficsim.animation.network.NodeAnimation.NodeData;
import org.opentrafficsim.animation.road.BusStopAnimation;
import org.opentrafficsim.animation.road.BusStopAnimation.BusStopData;
import org.opentrafficsim.animation.road.CrossSectionElementAnimation.ShoulderData;
import org.opentrafficsim.animation.road.GtuGeneratorPositionAnimation;
import org.opentrafficsim.animation.road.GtuGeneratorPositionAnimation.GtuGeneratorPositionData;
import org.opentrafficsim.animation.road.LaneAnimation;
import org.opentrafficsim.animation.road.LaneAnimation.CenterLine;
import org.opentrafficsim.animation.road.LaneAnimation.LaneData;
import org.opentrafficsim.animation.road.LaneDetectorAnimation;
import org.opentrafficsim.animation.road.LaneDetectorAnimation.LoopDetectorData;
import org.opentrafficsim.animation.road.LaneDetectorAnimation.SinkData;
import org.opentrafficsim.animation.road.PriorityAnimation.PriorityData;
import org.opentrafficsim.animation.road.StripeAnimation.StripeData;
import org.opentrafficsim.animation.road.TrafficLightAnimation;
import org.opentrafficsim.animation.road.TrafficLightAnimation.TrafficLightData;
import org.opentrafficsim.core.geometry.CurveFlattener;
import org.opentrafficsim.editor.Coalesced;
import org.opentrafficsim.editor.ComboBoxSearchSupport;
import org.opentrafficsim.editor.EdtQueue;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.Undo;
import org.opentrafficsim.editor.XsdPaths;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;
import org.opentrafficsim.editor.extensions.map.edit.MapInputListener;
import org.opentrafficsim.editor.listeners.Subscriptions;
import org.opentrafficsim.road.network.factory.xml.utils.RoadLayoutOffsets.CseData;
import org.opentrafficsim.road.network.factory.xml.utils.StripeSynchronization;
import org.opentrafficsim.swing.gui.AppearanceControlComboBox;
import org.opentrafficsim.swing.gui.PropertiesStore;

import nl.tudelft.simulation.dsol.animation.Locatable;
import nl.tudelft.simulation.dsol.animation.d2.Renderable2d;
import nl.tudelft.simulation.dsol.simulators.AnimatorInterface;
import nl.tudelft.simulation.dsol.swing.animation.d2.InputListener;
import nl.tudelft.simulation.naming.context.ContextInterface;
import nl.tudelft.simulation.naming.context.Contextualized;
import nl.tudelft.simulation.naming.context.JvmContext;

/**
 * Editor map.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class EditorMap extends JPanel implements EventListener, EventProducer
{

    /** Serialization version UID. */
    private static final long serialVersionUID = 20231010L;

    /** Event fired when availability of a defined road-layout listener changed. */
    static final EventType ROADLAYOUT_AVAILABILITY_CHANGED = new EventType("ROADLAYOUT_AVAILABILITY_CHANGED",
            new MetaData("Road-layout listener availability changed",
                    "A defined road-layout listener became available or unavailable.",
                    new ObjectDescriptor("node", "Defined road-layout node.", XsdTreeNode.class)));

    /** Event fired when availability of a StripeType changed. */
    static final EventType STRIPETYPE_AVAILABILITY_CHANGED = new EventType("STRIPETYPE_AVAILABILITY_CHANGED",
            new MetaData("StripeType availability changed", "A StripeType became available or unavailable.",
                    new ObjectDescriptor("node", "StripeType node.", XsdTreeNode.class)));

    /** Event fired when availability of the network-level flattener listener changed. */
    static final EventType NETWORK_FLATTENER_AVAILABILITY_CHANGED = new EventType("NETWORK_FLATTENER_AVAILABILITY_CHANGED",
            new MetaData("Network flattener listener availability changed",
                    "The network-level flattener listener became available or unavailable."));

    /** Event fired when link geometry was recalculated. */
    static final EventType LINK_GEOMETRY_CHANGED =
            new EventType("LINK_GEOMETRY_CHANGED", new MetaData("Link geometry changed", "A link recalculated its geometry.",
                    new ObjectDescriptor("node", "Link node with recalculated geometry.", XsdTreeNode.class)));

    /** Name of the map tab in the editor. */
    public static final String MAP_TAB = "Map";

    /** All types that are valid to show in the map. */
    private static final Set<String> TYPES = Set.of(XsdPaths.CENTROID, XsdPaths.CONNECTOR, XsdPaths.NODE, XsdPaths.LINK,
            XsdPaths.TRAFFIC_LIGHT, XsdPaths.SINK, XsdPaths.GENERATOR, XsdPaths.LIST_GENERATOR);

    /** Color for links with the selected link type. */
    private static final Color LINK_TYPE_COLOR =
            OtsEditor.PROPERTIES_STORE.getColorOrDefault("map.linkTypeColor", Color.GREEN.darker());

    /** Link shapes. */
    public static final List<String> LINK_SHAPES = List.of("Straight", "Bezier", "Clothoid", "Arc", "PolyLine");

    /** Event map. */
    private final EventListenerMap eventMap = new EventListenerMap();

    /** Context provider. */
    private final Contextualized contextualized;

    /** Editor. */
    private final OtsEditor editor;

    /** Panel to draw in. */
    private final MapVisualizationPanel visualizationPanel;

    /** Panel with tools. */
    private final JPanel toolPanel;

    /** Add mode button. */
    private AbstractButton addModeButton;

    /** Centroid mode button. */
    private AbstractButton centroidModeButton;

    /** Auto-fix button. */
    private AbstractButton autoFixButton;

    /** Default shape selector. */
    private JComboBox<String> defaultShape;

    /** Default road layout selector. */
    private JComboBox<String> defaultRoadLayout;

    /** Road layout paint button. */
    private AbstractButton roadLayoutApplyButton;

    /** Default link type selector. */
    private JComboBox<String> defaultLinkType;

    /** Link type paint button. */
    private AbstractButton linkTypeApplyButton;

    /** Link type show button. */
    private AbstractButton linkTypeShowButton;

    /** Current document root. */
    private XsdTreeNodeRoot root;

    /** Defined road layouts represented in the selector. */
    private final Map<XsdTreeNode, String> definedRoadLayouts = new LinkedHashMap<>();

    /** Defined link types represented in the selector. */
    private final Map<XsdTreeNode, String> definedLinkTypes = new LinkedHashMap<>();

    /** Panel with toggles. */
    private final JPanel togglePanel;

    /** All map data's drawn (or hidden as they are invalid). */
    private final LinkedHashMap<XsdTreeNode, MapData> datas = new LinkedHashMap<>();

    /** Weak references to all created link data's. */
    private final WeakHashMap<MapLinkData, Object> links = new WeakHashMap<>();

    /** Type nodes for which listeners are currently registered. */
    private final Set<XsdTreeNode> listenedTypeNodes = new LinkedHashSet<>();

    /** Listeners to road layouts. */
    private final LinkedHashMap<XsdTreeNode, RoadLayoutListener> roadLayoutListeners = new LinkedHashMap<>();

    /** Listeners to stripe types. */
    private final LinkedHashMap<XsdTreeNode, AutoCloseable> stripeTypeListeners = new LinkedHashMap<>();

    /** Listener to flattener at network level. */
    private FlattenerListener networkFlattenerListener;

    /** Input listener. */
    private MapInputListener inputListener;

    /** Animation objects of all data's drawn. */
    private final LinkedHashMap<XsdTreeNode, Renderable2d<?>> animations = new LinkedHashMap<>();

    /** Map of toggle names to toggle animation classes. */
    private Map<String, Class<? extends Locatable>> toggleLocatableMap = new LinkedHashMap<>();

    /** Map of synchronizable stripes. */
    private Map<MapStripeData, SynchronizableMapStripe> synStripes = new LinkedHashMap<>();

    /** Preferred road layout definition to select in the next selector rebuild. */
    private XsdTreeNode preferredRoadLayoutNode;

    /** Preferred link type definition to select in the next selector rebuild. */
    private XsdTreeNode preferredLinkTypeNode;

    /** Schedules synchronization of stripes. */
    private final Coalesced stripeSynchronization = new Coalesced(() ->
    {
        synchronizeStripes();
        this.updater.update();
    });

    /** Schedules clearing of cached lane connection information. */
    private final Coalesced laneConnectionCacheClear = new Coalesced(this::clearLaneConnectionCaches);

    /** Job counter to prevent stale results from being set. */
    private long iconGeneration;

    /** Schedules rebuilding of the road layout selector. */
    private final Coalesced roadLayoutUpdate = new Coalesced(() ->
    {
        XsdTreeNode selection = this.preferredRoadLayoutNode;
        this.preferredRoadLayoutNode = null;
        updateRoadLayoutIcons();
        updateDefinedItems(this.defaultRoadLayout, this.definedRoadLayouts, selection);
    });

    /** Schedules rebuilding of the link type selector. */
    private final Coalesced linkTypeUpdate = new Coalesced(() ->
    {
        XsdTreeNode selection = this.preferredLinkTypeNode;
        this.preferredLinkTypeNode = null;
        updateDefinedItems(this.defaultLinkType, this.definedLinkTypes, selection);
    });

    /** Icons of defined road layouts. */
    private final Map<XsdTreeNode, Icon> roadLayoutIcons = new LinkedHashMap<>();

    /** Road layouts of which the icon needs to be regenerated. */
    private final Set<XsdTreeNode> dirtyRoadLayoutIcons = new LinkedHashSet<>();

    /** Updates the icon of a road layout on any change below its node. */
    private final EventListener roadLayoutIconListener = (event) ->
    {
        if (event.getType().equals(SubtreeListener.CHANGE_EVENT))
        {
            this.dirtyRoadLayoutIcons.add((XsdTreeNode) event.getContent());
            this.roadLayoutUpdate.request();
        }
    };

    /** Updater of map animation. */
    private final MapUpdater updater = new MapUpdater();

    /**
     * Constructor.
     * @param contextualized context provider.
     * @param editor editor
     * @throws RemoteException context binding problem
     * @throws NamingException context binding problem
     */
    private EditorMap(final Contextualized contextualized, final OtsEditor editor) throws RemoteException, NamingException
    {
        super(new BorderLayout());
        this.contextualized = contextualized;
        this.editor = editor;
        this.editor.getUndo().addListener(this, Undo.UNDO_EVENT);

        this.visualizationPanel = new MapVisualizationPanel(new Bounds2d(500, 500), this.updater, contextualized.getContext());
        this.visualizationPanel.setShowGrid(OtsEditor.PROPERTIES_STORE.getOptionalBoolean("map.grid").orElse(true));
        this.updater.addListener(this.visualizationPanel, AnimatorInterface.UPDATE_ANIMATION_EVENT);
        this.visualizationPanel.setBackground(Color.GRAY);
        this.visualizationPanel.setShowToolTip(false);
        editor.addListener(this, OtsEditor.NEW_FILE);
        add(this.visualizationPanel, BorderLayout.CENTER);
        setupMapListeners();

        this.toolPanel = new JPanel();
        setupTools();

        this.togglePanel = new JPanel();
        setAnimationToggles();
        this.togglePanel.setLayout(new BoxLayout(this.togglePanel, BoxLayout.Y_AXIS));
        add(this.togglePanel, BorderLayout.WEST);
    }

    /**
     * Setup listeners for visual editing in the map.
     */
    private void setupMapListeners()
    {
        for (MouseListener ml : this.visualizationPanel.getMouseListeners())
        {
            if (ml instanceof InputListener il)
            {
                this.visualizationPanel.removeMouseListener(il);
                this.visualizationPanel.removeMouseMotionListener(il);
                this.visualizationPanel.removeMouseWheelListener(il);
                this.visualizationPanel.removeKeyListener(il);
            }
        }
        this.inputListener = new MapInputListener(this.editor, this);
        this.visualizationPanel.addMouseListener(this.inputListener);
        this.visualizationPanel.addMouseMotionListener(this.inputListener);
        this.visualizationPanel.addMouseWheelListener(this.inputListener);
        this.visualizationPanel.addKeyListener(this.inputListener);
    }

    /**
     * Sets up all the tool in the tool panel on top.
     */
    private void setupTools()
    {
        this.toolPanel.setMinimumSize(new Dimension(350, 28));
        this.toolPanel.setPreferredSize(new Dimension(350, 28));
        this.toolPanel.setLayout(new BoxLayout(this.toolPanel, BoxLayout.X_AXIS));
        this.toolPanel.add(Box.createHorizontalStrut(5));

        Dimension buttonSize = new Dimension(24, 24);
        int iconSize = 18;
        Dimension applyButtonSize = new Dimension(19, 22);
        int applyIconSize = 16;
        Dimension shapeSizeSmall = new Dimension(80, 22);
        Dimension shapeSizeLarge = new Dimension(100, 22);
        Dimension definitionSizeSmall = new Dimension(50, 22);
        Dimension definitionSizeMedium = new Dimension(150, 22);
        Dimension definitionSizeLarge = new Dimension(180, 22);
        Border applyBorder = new CompoundBorder(new MatteBorder(1, 0, 1, 1, MetalLookAndFeel.getControlDarkShadow()),
                new EmptyBorder(0, 1, 0, 0));

        // add tools
        String modifier =
                Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() == InputEvent.META_DOWN_MASK ? "\u2318" : "ctrl";
        this.addModeButton = createToolButton(buttonSize, "AddMode24.png", "Add mode (" + modifier + ")", true, iconSize);
        this.centroidModeButton =
                createToolButton(buttonSize, "Centroid24.png", "Add centroid rather than node (shift)", true, iconSize);
        this.autoFixButton =
                createToolButton(buttonSize, "AutoFix24.png", "Automatically align node directions", true, iconSize);
        storedToggleSetting(this.addModeButton, "addMode");
        storedToggleSetting(this.centroidModeButton, "centroidMode");
        storedToggleSetting(this.autoFixButton, "autoFix");

        // shape
        this.toolPanel.add(Box.createHorizontalStrut(5));
        this.defaultShape = new AppearanceControlComboBox<>();
        this.defaultShape.setModel(new DefaultComboBoxModel<>(LINK_SHAPES.toArray(new String[LINK_SHAPES.size()])));
        setSize(this.defaultShape, shapeSizeSmall, shapeSizeLarge);
        this.defaultShape.setToolTipText("Shape for new links");
        Map<String,
                Icon> shapeIcons = Map.of("straight", IconUtil.of("Straight24.png").imageSize(iconSize, iconSize).get(),
                        "bezier", IconUtil.of("Bezier24.png").imageSize(iconSize, iconSize).get(), "clothoid",
                        IconUtil.of("Clothoid24.png").imageSize(iconSize, iconSize).get(), "arc",
                        IconUtil.of("Arc24.png").imageSize(iconSize, iconSize).get(), "polyline",
                        IconUtil.of("PolyLine24.png").imageSize(iconSize, iconSize).get());
        DefaultListCellRenderer shapeRenderer = new DefaultListCellRenderer();
        this.defaultShape.setRenderer((list, value, index, isSelected, cellHasFocus) ->
        {
            JLabel label = (JLabel) shapeRenderer.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            String shapeId = label.getText().toLowerCase();
            label.setIcon(shapeIcons.get(shapeId));
            return label;
        });
        String key = PropertiesStore.key("map.shape");
        String value = OtsEditor.PROPERTIES_STORE.getOptionalProperty(key).orElse("Straight");
        this.defaultShape.setSelectedItem(value);
        this.defaultShape.addActionListener(
                (a) -> OtsEditor.PROPERTIES_STORE.setProperty(key, (String) this.defaultShape.getSelectedItem()));
        OtsEditor.PROPERTIES_STORE.setProperty(key, value);
        this.toolPanel.add(this.defaultShape);

        // layout
        this.toolPanel.add(Box.createHorizontalStrut(5));
        this.defaultRoadLayout = new AppearanceControlComboBox<>();
        ListCellRenderer<? super String> roadLayoutRenderer =
                definitionRenderer("RoadLayout24.png", iconSize, "<no layout>", this.defaultRoadLayout);
        this.defaultRoadLayout.setRenderer((list, item, index, isSelected, cellHasFocus) ->
        {
            JLabel label =
                    (JLabel) roadLayoutRenderer.getListCellRendererComponent(list, item, index, isSelected, cellHasFocus);
            if (item != null)
            {
                Icon icon = getRoadLayoutIcon((String) item);
                if (icon != null)
                {
                    label.setIcon(icon);
                }
            }
            return label;
        });
        this.defaultRoadLayout.setModel(new DefaultComboBoxModel<>(new String[] {}));
        setSize(this.defaultRoadLayout, definitionSizeSmall, definitionSizeLarge);
        this.defaultRoadLayout.setToolTipText("Road layout for new links");
        ComboBoxSearchSupport.install(this.defaultRoadLayout, "defaultRoadLayout");
        this.toolPanel.add(this.defaultRoadLayout);
        this.roadLayoutApplyButton =
                createToolButton(applyButtonSize, "Apply24.png", "Apply road layout to selection", false, applyIconSize);
        this.roadLayoutApplyButton.setBorder(applyBorder);
        this.roadLayoutApplyButton.addActionListener((a) ->
        {
            String selected = (String) this.defaultRoadLayout.getSelectedItem();
            if (selected != null)
            {
                this.inputListener.applyRoadLayoutToSelection(selected);
            }
        });

        // link type
        this.toolPanel.add(Box.createHorizontalStrut(5));
        this.defaultLinkType = new AppearanceControlComboBox<>();
        this.defaultLinkType.setRenderer(definitionRenderer("Link24.png", iconSize, "<no link type>", this.defaultLinkType));
        this.defaultLinkType.setModel(new DefaultComboBoxModel<>(new String[] {}));
        setSize(this.defaultLinkType, definitionSizeSmall, definitionSizeMedium);
        this.defaultLinkType.setToolTipText("Link type for new links and connectors");
        ComboBoxSearchSupport.install(this.defaultLinkType, "defaultLinkType");
        this.defaultLinkType.addActionListener((a) -> updateLinkTypeColors());
        this.toolPanel.add(this.defaultLinkType);
        this.linkTypeApplyButton =
                createToolButton(applyButtonSize, "Apply24.png", "Apply link type to selection", false, applyIconSize);
        this.linkTypeApplyButton.setBorder(applyBorder);
        this.linkTypeApplyButton.addActionListener((a) ->
        {
            String selected = (String) this.defaultLinkType.getSelectedItem();
            if (selected != null)
            {
                this.inputListener.applyLinkTypeToSelection(selected);
            }
        });
        this.linkTypeShowButton =
                createToolButton(applyButtonSize, "Eye24.png", "Show links with link type", true, applyIconSize);
        this.linkTypeShowButton.setBorder(applyBorder);
        storedToggleSetting(this.linkTypeShowButton, "showLinkType");
        this.linkTypeShowButton.addActionListener((a) -> updateLinkTypeColors());

        // filler
        this.toolPanel.add(Box.createHorizontalStrut(5));
        Dimension minDim = new Dimension(0, 1);
        Dimension prefDim = new Dimension(0, 1);
        Dimension maxDim = new Dimension(5000, 1);
        this.toolPanel.add(new Filler(minDim, prefDim, maxDim)); // pushes further elements right aligned

        addViewButtons(buttonSize, iconSize);

        add(this.toolPanel, BorderLayout.NORTH);
    }

    /**
     * Adds view buttons.
     * @param buttonSize button size
     * @param iconSize icon size
     */
    private void addViewButtons(final Dimension buttonSize, final int iconSize)
    {
        this.toolPanel.add(Box.createHorizontalStrut(5));
        JButton resetY = new JButton(IconUtil.of("UpDown24.png").imageSize(iconSize, iconSize).get());
        setSize(resetY, buttonSize, buttonSize);
        resetY.setFocusPainted(false);
        resetY.setToolTipText("Reset Y-zoom");
        resetY.addActionListener((e) -> this.visualizationPanel.resetZoomY());
        this.toolPanel.add(resetY);

        JButton extent = new JButton(IconUtil.of("ZoomAll24.png").imageSize(iconSize, iconSize).get());
        setSize(extent, buttonSize, buttonSize);
        extent.setFocusPainted(false);
        extent.setToolTipText("Zoom whole network");
        extent.addActionListener((e) -> safeZoomAll());
        this.toolPanel.add(extent);

        JButton grid = new JButton(IconUtil.of("Grid24.png").imageSize(iconSize, iconSize).get());
        setSize(grid, buttonSize, buttonSize);
        grid.setFocusPainted(false);
        grid.setToolTipText("Toggle grid on/off");
        grid.addActionListener((e) ->
        {
            this.visualizationPanel.setShowGrid(!this.visualizationPanel.isShowGrid());
            OtsEditor.PROPERTIES_STORE.setBoolean("map.grid", this.visualizationPanel.isShowGrid());
            this.updater.update();
        });
        this.toolPanel.add(grid);
        this.toolPanel.add(Box.createHorizontalStrut(5));
    }

    /**
     * Sets stored selected state on toggle and makes sure any change in the state is stored.
     * @param button button
     * @param key key (without "map.toggle.", this method will add this part)
     */
    private void storedToggleSetting(final AbstractButton button, final String key)
    {
        String keyAddress = PropertiesStore.key("map.toggle." + key);
        boolean toggleOn = OtsEditor.PROPERTIES_STORE.getOptionalBoolean(keyAddress).orElse(false);
        button.setSelected(toggleOn);
        button.addActionListener((a) -> OtsEditor.PROPERTIES_STORE.setBoolean(keyAddress, button.isSelected()));
        OtsEditor.PROPERTIES_STORE.setBoolean(keyAddress, toggleOn);
    }

    /**
     * Updates the color of all links based on the link type shown in the map, if the link type show button is selected.
     */
    private void updateLinkTypeColors()
    {
        for (MapLinkData linkData : this.links.keySet())
        {
            updateLinkTypeColor(linkData);
        }
        this.updater.update();
    }

    /**
     * Updates the color of a link based on the link type shown in the map, if the link type show button is selected.
     * @param linkData link data
     */
    void updateLinkTypeColor(final MapLinkData linkData)
    {
        Renderable2d<?> animation = this.animations.get(linkData.getNode());
        if (animation instanceof LinkAnimation linkAnimation)
        {
            String selected = (String) this.defaultLinkType.getSelectedItem();
            if (this.linkTypeShowButton.isSelected() && selected != null
                    && selected.equals(linkData.getNode().getAttributeValueOrDefault("Type")))
            {
                linkAnimation.setColor(LINK_TYPE_COLOR);
            }
            else
            {
                linkAnimation.resetColor();
            }
        }
    }

    /**
     * Sets small as minimum and large as preferred and maximum size.
     * @param component component
     * @param small small size
     * @param large large size
     */
    private void setSize(final JComponent component, final Dimension small, final Dimension large)
    {
        component.setMinimumSize(small);
        component.setPreferredSize(large);
        component.setMaximumSize(large);
    }

    /**
     * Creates a toggle button for the tool bar.
     * @param buttonSize button size
     * @param icon icon name
     * @param toolTip tool tip
     * @param toggle toggle or trigger
     * @param iconSize size of icon
     * @return a toggle button for the tool bar
     */
    private AbstractButton createToolButton(final Dimension buttonSize, final String icon, final String toolTip,
            final boolean toggle, final int iconSize)
    {
        Icon i = IconUtil.of(icon).imageSize(iconSize, iconSize).get();
        AbstractButton button = toggle ? new JToggleButton(i) : new JButton(i);
        button.setFocusPainted(false);
        button.setPreferredSize(buttonSize);
        button.setMinimumSize(buttonSize);
        button.setMaximumSize(buttonSize);
        button.setToolTipText(toolTip);
        this.toolPanel.add(button);
        return button;
    }

    /**
     * Returns renderer for combo box with icon in main bar only.
     * @param icon icon name
     * @param iconSize icon size
     * @param emptyText text in the main bar if there are no options
     * @param comboBox combo box this will be the renderer for
     * @return renderer for combo box with icon in main bar only
     */
    private ListCellRenderer<? super String> definitionRenderer(final String icon, final int iconSize, final String emptyText,
            final JComboBox<String> comboBox)
    {
        Icon linkTypeIcon = IconUtil.of(icon).gray().imageSize(iconSize, iconSize).get();
        DefaultListCellRenderer linkTypeRenderer = new DefaultListCellRenderer();
        return (list, value, index, isSelected, cellHasFocus) ->
        {
            JLabel label = (JLabel) linkTypeRenderer.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            label.setIcon(index == -1 ? linkTypeIcon : null);
            if (value == null)
            {
                label.setText(emptyText);
                comboBox.setForeground(Color.LIGHT_GRAY);
            }
            else
            {
                comboBox.setForeground(Color.BLACK);
            }
            return label;
        };
    }

    /**
     * Zoom all, or home extent if there are no objects.
     */
    private void safeZoomAll()
    {
        if (!this.visualizationPanel.getElements().isEmpty())
        {
            try
            {
                this.visualizationPanel.zoomAll();
                return;
            }
            catch (ArithmeticException | IllegalArgumentException exception)
            {
                // elements may not have a valid location (yet), use the home extent instead
            }
        }
        try
        {
            this.visualizationPanel.home();
        }
        catch (Exception ex)
        {
            EdtQueue.invokeLater(() -> this.visualizationPanel.home());
        }
    }

    /**
     * Sets the animation toggles as useful for in the editor.
     */
    private void setAnimationToggles()
    {
        addToggle("Node", NodeData.class, "Node24.png", "Show/hide nodes", true, false);
        addToggle("NodeId", NodeAnimation.Text.class, "Id24.png", "Show/hide node ids", false, true);
        addToggle("Link", LinkData.class, "Link24.png", "Show/hide links", true, false);
        addToggle("LinkId", LinkAnimation.Text.class, "Id24.png", "Show/hide link ids", false, true);
        addToggle("Priority", PriorityData.class, "Priority24.png", "Show/hide link priority", true, false);
        addToggle("Lane", LaneData.class, "Lane24.png", "Show/hide lanes", true, false);
        addToggle("LaneId", LaneAnimation.Text.class, "Id24.png", "Show/hide lane ids", false, true);
        addToggle("Stripe", StripeData.class, "Stripe24.png", "Show/hide stripes", true, false);
        addToggle("LaneCenter", CenterLine.class, "CenterLine24.png", "Show/hide lane center lines", false, true);
        addToggle("Shoulder", ShoulderData.class, "Shoulder24.png", "Show/hide shoulders", true, false);
        addToggle("Generator", GtuGeneratorPositionData.class, "Generator24.png", "Show/hide generators", true, false);
        addToggle("Sink", SinkData.class, "Sink24.png", "Show/hide sinks", true, true);
        addToggle("Detector", LoopDetectorData.class, "Detector24.png", "Show/hide loop detectors", true, false);
        addToggle("DetectorId", LoopDetectorData.Text.class, "Id24.png", "Show/hide loop detector ids", false, true);
        addToggle("Light", TrafficLightData.class, "TrafficLight24.png", "Show/hide traffic lights", true, false);
        addToggle("LightId", TrafficLightAnimation.Text.class, "Id24.png", "Show/hide traffic light ids", false, true);
        addToggle("Bus", BusStopData.class, "BusStop24.png", "Show/hide bus stops", true, false);
        addToggle("BusId", BusStopAnimation.Text.class, "Id24.png", "Show/hide bus stop ids", false, true);
    }

    /**
     * Add a button for toggling an animation class on or off. Button icons for which 'idButton' is true will be placed to the
     * right of the previous button, which should be the corresponding button without the id. An example is an icon for
     * showing/hiding the class 'Lane' followed by the button to show/hide the Lane ids.
     * @param name the name of the button
     * @param locatableClass the class for which the button holds (e.g., GTU.class)
     * @param iconPath the path to the 24x24 icon to display
     * @param toolTipText the tool tip text to show when hovering over the button
     * @param initiallyVisible whether the class is initially shown or not
     * @param idButton id button that needs to be placed next to the previous button
     */
    public void addToggle(final String name, final Class<? extends Locatable> locatableClass, final String iconPath,
            final String toolTipText, final boolean initiallyVisible, final boolean idButton)
    {
        JToggleButton button;
        Icon icon = IconUtil.of(iconPath).get();
        Icon unIcon = IconUtil.of(iconPath).gray().get();
        button = new JCheckBox();
        button.setSelectedIcon(icon);
        button.setIcon(unIcon);
        button.setPreferredSize(new Dimension(32, 28));
        button.setName(name);
        button.setEnabled(true);
        String key = "map.toggle." + PropertiesStore.key(name);
        boolean toggleOn = OtsEditor.PROPERTIES_STORE.getOptionalBoolean(key).orElse(initiallyVisible);
        button.setSelected(toggleOn);
        OtsEditor.PROPERTIES_STORE.setBoolean(key, toggleOn);
        button.setActionCommand(name);
        button.setToolTipText(toolTipText);
        button.addActionListener(new ActionListener()
        {
            @Override
            public void actionPerformed(final ActionEvent e)
            {
                String actionCommand = e.getActionCommand();
                if (EditorMap.this.toggleLocatableMap.containsKey(actionCommand))
                {
                    Class<? extends Locatable> locatableClass = EditorMap.this.toggleLocatableMap.get(actionCommand);
                    EditorMap.this.visualizationPanel.toggleClass(locatableClass);
                    OtsEditor.PROPERTIES_STORE.setBoolean(key, EditorMap.this.visualizationPanel.isShowClass(locatableClass));
                    EditorMap.this.togglePanel.repaint();
                }
            }
        });

        // place an Id button to the right of the corresponding content button
        if (idButton && this.togglePanel.getComponentCount() > 0)
        {
            JPanel lastToggleBox = (JPanel) this.togglePanel.getComponent(this.togglePanel.getComponentCount() - 1);
            lastToggleBox.add(button);
        }
        else
        {
            JPanel toggleBox = new JPanel();
            toggleBox.setLayout(new BoxLayout(toggleBox, BoxLayout.X_AXIS));
            toggleBox.add(button);
            this.togglePanel.add(toggleBox);
            toggleBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        if (toggleOn)
        {
            this.visualizationPanel.showClass(locatableClass);
        }
        else
        {
            this.visualizationPanel.hideClass(locatableClass);
        }
        this.toggleLocatableMap.put(name, locatableClass);
    }

    /**
     * Builds a map panel with an animator and context.
     * @param editor editor
     * @return map
     * @throws RemoteException context binding problem
     * @throws NamingException context binding problem
     */
    public static EditorMap build(final OtsEditor editor) throws RemoteException, NamingException
    {
        ContextInterface context = new JvmContext("ots-context");
        Contextualized contextualized = new Contextualized()
        {
            @Override
            public ContextInterface getContext()
            {
                return context;
            }
        };
        return new EditorMap(contextualized, editor);
    }

    @Override
    public void notify(final Event event)
    {
        if (event.getType().equals(OtsEditor.NEW_FILE))
        {
            newFileEvent(event);
        }
        else if (event.getType().equals(XsdTreeNodeRoot.NODE_CREATED))
        {
            nodeCreatedEvent(event);
        }
        else if (event.getType().equals(XsdTreeNodeRoot.NODE_REMOVED))
        {
            nodeRemovedEvent(event);
        }
        else if (event.getType().equals(XsdTreeNode.ACTIVATION_CHANGED))
        {
            activationChangedEvent(event);
        }
        else if (event.getType().equals(XsdTreeNode.OPTION_CHANGED))
        {
            optionChangedEvent(event);
        }
        else if (event.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED))
        {
            attributeChangedEvent(event);
        }
        else if (event.getType().equals(Undo.UNDO_EVENT))
        {
            @SuppressWarnings("unchecked")
            Collection<XsdTreeNode> nodes = (Collection<XsdTreeNode>) event.getContent();
            // first let any invokeLater as a response to the undo changes occur (e.g. XsdTreeTableModel.restoreSelection())
            EdtQueue.invokeLater(() -> this.inputListener.setSelection(nodes));
        }
    }

    /**
     * New file event.
     * @param event event
     */
    private void newFileEvent(final Event event)
    {
        if (this.root != null)
        {
            this.root.removeListener(this, XsdTreeNodeRoot.NODE_CREATED);
            this.root.removeListener(this, XsdTreeNodeRoot.NODE_REMOVED);
        }
        for (XsdTreeNode node : new LinkedHashSet<>(this.listenedTypeNodes))
        {
            unregisterTypeNodeListeners(node);
        }
        this.definedRoadLayouts.keySet().forEach((node) ->
        {
            node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
            node.removeListener(this, XsdTreeNode.ACTIVATION_CHANGED);
        });
        this.definedLinkTypes.keySet().forEach((node) ->
        {
            node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
            node.removeListener(this, XsdTreeNode.ACTIVATION_CHANGED);
        });
        this.definedRoadLayouts.clear();
        this.definedLinkTypes.clear();
        this.preferredRoadLayoutNode = null;
        this.preferredLinkTypeNode = null;
        this.roadLayoutUpdate.request();
        this.linkTypeUpdate.request();
        for (XsdTreeNode node : new LinkedHashSet<>(this.datas.keySet()))
        {
            remove(node);
        }
        this.datas.clear();
        this.links.clear();
        for (Renderable2d<?> animation : this.animations.values())
        {
            removeAnimation(animation);
        }
        this.animations.clear();
        this.synStripes.clear();
        for (RoadLayoutListener roadLayoutListener : this.roadLayoutListeners.values())
        {
            roadLayoutListener.destroy();
        }
        this.roadLayoutListeners.clear();
        this.roadLayoutIcons.clear();
        this.dirtyRoadLayoutIcons.clear();
        if (this.networkFlattenerListener != null)
        {
            this.networkFlattenerListener.destroy();
            this.networkFlattenerListener = null;
        }
        this.root = (XsdTreeNodeRoot) event.getContent();
        this.root.addListener(this, XsdTreeNodeRoot.NODE_CREATED);
        this.root.addListener(this, XsdTreeNodeRoot.NODE_REMOVED);
        initializeNetworkFlattenerListener();
        EdtQueue.invokeLater(this::safeZoomAll);
    }

    /**
     * Node created event.
     * @param event event
     */
    private void nodeCreatedEvent(final Event event)
    {
        Object[] content = (Object[]) event.getContent();
        XsdTreeNode node = (XsdTreeNode) content[0];
        if (isDefinedItem(node))
        {
            node.addListener(this, XsdTreeNode.ATTRIBUTE_CHANGED, ReferenceType.WEAK);
            node.addListener(this, XsdTreeNode.ACTIVATION_CHANGED, ReferenceType.WEAK);
            updateDefinedItem(node);
        }
        if (isType(node))
        {
            registerTypeNodeListeners(node);
            if (node.isActive())
            {
                add(node);
            }
        }
        else if (node.getPathString().equals(XsdPaths.DEFINED_ROADLAYOUT))
        {
            addRoadLayout(node);
        }
        else if (node.getPathString().equals(XsdPaths.DEFINED_STRIPETYPE))
        {
            AutoCloseable stripeTypeListener = Subscriptions.node(node, (e) ->
            {
                if (e.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED))
                {
                    Object[] c = (Object[]) e.getContent();
                    if (!"Id".equals(c[1]))
                    {
                        return;
                    }
                }
                notifyStripeTypeAvailabilityChanged(node);
            }, XsdTreeNode.ACTIVATION_CHANGED, XsdTreeNode.ATTRIBUTE_CHANGED);
            this.stripeTypeListeners.put(node, stripeTypeListener);
            notifyStripeTypeAvailabilityChanged(node);
        }
        else if (XsdPaths.NETWORK_FLATTENER.equals(node.getPathString()))
        {
            initializeNetworkFlattenerListener();
            notifyNetworkFlattenerListenerChanged();
        }
        // When a node is restored, child nodes may also be restored later.
        EdtQueue.invokeLater(this.updater::update);
    }

    /**
     * Node removed event.
     * @param event event
     */
    private void nodeRemovedEvent(final Event event)
    {
        Object[] content = (Object[]) event.getContent();
        XsdTreeNode node = (XsdTreeNode) content[0];
        unregisterTypeNodeListeners(node);
        if (isDefinedItem(node) || this.definedRoadLayouts.containsKey(node) || this.definedLinkTypes.containsKey(node))
        {
            node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
            node.removeListener(this, XsdTreeNode.ACTIVATION_CHANGED);
            removeDefinedItem(node);
        }
        else if (this.datas.containsKey(node)) // node.isType does not work as parent is gone, i.e. type is just "Node"
        {
            remove(node); // updates animation panel
        }
        else if (node.getPathString().equals(XsdPaths.DEFINED_ROADLAYOUT))
        {
            removeRoadLayout(node);
        }
        else if (node.getPathString().equals(XsdPaths.DEFINED_STRIPETYPE))
        {
            notifyStripeTypeAvailabilityChanged(node);
            Subscriptions.closeQuietly(this.stripeTypeListeners.remove(node));
        }
        else if (XsdPaths.NETWORK_FLATTENER.equals(node.getPathString()))
        {
            if (this.networkFlattenerListener != null)
            {
                this.networkFlattenerListener.destroy();
                this.networkFlattenerListener = null;
            }
            notifyNetworkFlattenerListenerChanged();
        }
        this.updater.update();
    }

    /**
     * Activation changed event.
     * @param event event
     */
    private void activationChangedEvent(final Event event)
    {
        Object[] content = (Object[]) event.getContent();
        XsdTreeNode node = (XsdTreeNode) content[0];
        if (isDefinedItem(node))
        {
            updateDefinedItem(node);
        }
        if (isType(node))
        {
            if ((boolean) content[1])
            {
                add(node);
            }
            else
            {
                remove(node);
            }
        }
        else if (XsdPaths.DEFINED_ROADLAYOUT.equals(node.getPathString()))
        {
            if ((boolean) content[1])
            {
                addRoadLayout(node);
            }
            else
            {
                removeRoadLayout(node);
            }
        }
        else if (XsdPaths.NETWORK_FLATTENER.equals(node.getPathString()))
        {
            if ((boolean) content[1])
            {
                initializeNetworkFlattenerListener();
            }
            notifyNetworkFlattenerListenerChanged();
        }
        this.updater.update();
    }

    /**
     * Option changed event.
     * @param event event
     */
    private void optionChangedEvent(final Event event)
    {
        Object[] content = (Object[]) event.getContent();
        XsdTreeNode node = (XsdTreeNode) content[0];
        XsdTreeNode selected = (XsdTreeNode) content[1];
        XsdTreeNode previous = (XsdTreeNode) content[2];
        if (node.equals(selected))
        {
            if (isType(previous))
            {
                remove(previous);
            }
            if (isType(selected) && selected.isActive())
            {
                add(selected);
            }
        }
        this.updater.update();
    }

    /**
     * Attribute changed event.
     * @param event event
     */
    private void attributeChangedEvent(final Event event)
    {
        Object[] content = (Object[]) event.getContent();
        if ("Id".equals(content[1]))
        {
            XsdTreeNode node = (XsdTreeNode) content[0];
            if (isDefinedItem(node))
            {
                updateDefinedItem(node);
            }
        }
        this.updater.update();
    }

    /**
     * Whether a node defines a road layout or link type.
     * @param node node
     * @return whether the node defines a road layout or link type
     */
    private boolean isDefinedItem(final XsdTreeNode node)
    {
        return node.getPathString().equals(XsdPaths.DEFINED_ROADLAYOUT)
                || node.getPathString().equals(XsdPaths.DEFINED_LINKTYPE);
    }

    /**
     * Add or update a defined item in its selector.
     * @param node definition node
     */
    private void updateDefinedItem(final XsdTreeNode node)
    {
        boolean roadLayout = node.getPathString().equals(XsdPaths.DEFINED_ROADLAYOUT);
        Map<XsdTreeNode, String> definitions = roadLayout ? this.definedRoadLayouts : this.definedLinkTypes;
        JComboBox<String> comboBox = roadLayout ? this.defaultRoadLayout : this.defaultLinkType;
        Coalesced update = roadLayout ? this.roadLayoutUpdate : this.linkTypeUpdate;
        String previousId = definitions.get(node);
        boolean selectedNode = previousId != null && previousId.equals(comboBox.getSelectedItem());
        String id = node.isActive() ? node.getId() : null;
        if (id == null || id.isEmpty())
        {
            definitions.remove(node);
            if (selectedNode)
            {
                if (roadLayout)
                {
                    this.preferredRoadLayoutNode = null;
                }
                else
                {
                    this.preferredLinkTypeNode = null;
                }
            }
        }
        else
        {
            definitions.put(node, id);
            if (selectedNode)
            {
                if (roadLayout)
                {
                    this.preferredRoadLayoutNode = node;
                }
                else
                {
                    this.preferredLinkTypeNode = node;
                }
            }
        }
        update.request();
    }

    /**
     * Remove a definition from its selector.
     * @param node definition node
     */
    private void removeDefinedItem(final XsdTreeNode node)
    {
        if (this.definedRoadLayouts.remove(node) != null)
        {
            if (node.equals(this.preferredRoadLayoutNode))
            {
                this.preferredRoadLayoutNode = null;
            }
            this.roadLayoutUpdate.request();
        }
        if (this.definedLinkTypes.remove(node) != null)
        {
            if (node.equals(this.preferredLinkTypeNode))
            {
                this.preferredLinkTypeNode = null;
            }
            this.linkTypeUpdate.request();
        }
    }

    /**
     * Rebuild a selector, optionally preferring a selection identified by its definition node.
     * @param comboBox selector
     * @param definitions active definitions
     * @param preferredNode definition node to select if present
     */
    private void updateDefinedItems(final JComboBox<String> comboBox, final Map<XsdTreeNode, String> definitions,
            final XsdTreeNode preferredNode)
    {
        XsdTreeNode currentNode = getDefinitionNode(definitions, comboBox.getSelectedItem());
        XsdTreeNode nodeToSelect = preferredNode != null && definitions.containsKey(preferredNode) ? preferredNode
                : currentNode != null && definitions.containsKey(currentNode) ? currentNode : null;
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        definitions.values().forEach(model::addElement);
        if (nodeToSelect != null)
        {
            model.setSelectedItem(definitions.get(nodeToSelect));
        }
        comboBox.setModel(model);
        comboBox.setFocusable(!definitions.isEmpty());
    }

    /**
     * Returns the definition node that corresponds to a selector item.
     * @param definitions active definitions
     * @param item selector item, can be {@code null}
     * @return definition node, or {@code null} if the item is not a definition
     */
    private XsdTreeNode getDefinitionNode(final Map<XsdTreeNode, String> definitions, final Object item)
    {
        if (!(item instanceof String id))
        {
            return null;
        }
        for (Entry<XsdTreeNode, String> entry : definitions.entrySet())
        {
            if (id.equals(entry.getValue()))
            {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * Regenerates the icons of road layouts that changed since the previous update.
     */
    private void updateRoadLayoutIcons()
    {
        final long generation = ++this.iconGeneration;
        List<Map<XsdTreeNode, CseData>> iconData = new ArrayList<>();
        List<XsdTreeNode> iconNodes = new ArrayList<>();
        Eval eval = this.editor.getEval().get();
        Set<XsdTreeNode> snapShot = new LinkedHashSet<>(this.dirtyRoadLayoutIcons);
        for (XsdTreeNode node : snapShot)
        {
            RoadLayoutListener listener = this.roadLayoutListeners.get(node);
            if (listener == null)
            {
                this.roadLayoutIcons.remove(node);
            }
            else
            {
                iconData.add(listener.getData());
                iconNodes.add(node);
            }
        }

        this.editor.getWorker().scheduleWork(() ->
        {
            List<Icon> result = new ArrayList<>(iconData.size());
            try
            {
                for (int i = 0; i < iconData.size(); i++)
                {
                    result.add(RoadLayoutIcon.create(iconData.get(i), eval));
                }
            }
            catch (RuntimeException ex)
            {
                /*
                 * Likely a concurrent change leading to an invalid read somewhere; this is okay. The other change has the
                 * responsibility to schedule an update of the road layouts and icons. As we do not clear from
                 * dirtyRoadLayoutIcons, the later update should reflect the eventual state of the data.
                 */
                return;
            }

            EdtQueue.invokeLater(() ->
            {
                if (generation != this.iconGeneration)
                {
                    return;
                }
                for (int i = 0; i < iconData.size(); i++)
                {
                    XsdTreeNode node = iconNodes.get(i);
                    Icon icon = result.get(i);
                    if (icon == null)
                    {
                        this.roadLayoutIcons.remove(node);
                    }
                    else
                    {
                        this.roadLayoutIcons.put(node, icon);
                    }
                }
                this.dirtyRoadLayoutIcons.removeAll(snapShot);
                this.defaultRoadLayout.repaint();
            });
        });
    }

    /**
     * Returns the icon that represents the road layout with the given id.
     * @param id id of the road layout
     * @return icon, or {@code null} if no icon is available
     */
    private Icon getRoadLayoutIcon(final String id)
    {
        if (id == null)
        {
            return null;
        }
        for (Entry<XsdTreeNode, String> entry : this.definedRoadLayouts.entrySet())
        {
            if (id.equals(entry.getValue()))
            {
                return this.roadLayoutIcons.get(entry.getKey());
            }
        }
        return null;
    }

    /**
     * Returns whether the node is any of the visualized types.
     * @param node node
     * @return whether the node is any of the visualized types
     */
    private boolean isType(final XsdTreeNode node)
    {
        for (String type : TYPES)
        {
            if (node.isType(type))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Set the data as being valid to draw.
     * @param data data that is valid to draw
     */
    public void setValid(final MapData data)
    {
        XsdTreeNode node = data.getNode();
        if (this.animations.containsKey(node))
        {
            return;
        }
        this.animations.put(node, null); // skips adding animations through setValid downstream of animation creation
        Renderable2d<?> animation;
        if (node.getPathString().equals(XsdPaths.NODE) || node.getPathString().equals(XsdPaths.CENTROID))
        {
            animation = new NodeAnimation((MapNodeData) data, this.contextualized).setDynamic(true);
        }
        else if (node.getPathString().equals(XsdPaths.LINK) || node.getPathString().equals(XsdPaths.CONNECTOR))
        {
            animation = new LinkAnimation((MapLinkData) data, this.contextualized, 0.5f).setDynamic(true);
        }
        else if (node.getPathString().equals(XsdPaths.TRAFFIC_LIGHT))
        {
            animation = new TrafficLightAnimation((MapTrafficLightData) data, this.contextualized).setDynamic(true);
        }
        else if (node.getPathString().equals(XsdPaths.SINK))
        {
            animation = new LaneDetectorAnimation<SinkData>((SinkData) data, this.contextualized, Color.YELLOW, "Sink");
        }
        else if (node.getPathString().equals(XsdPaths.GENERATOR) || node.getPathString().equals(XsdPaths.LIST_GENERATOR))
        {
            animation = new GtuGeneratorPositionAnimation((GtuGeneratorPositionData) data, this.contextualized);
        }
        else
        {
            throw new UnsupportedOperationException("Data cannot be added by the map editor.");
        }
        this.animations.put(node, animation);
        if (data instanceof MapLinkData linkData)
        {
            updateLinkTypeColor(linkData);
        }
    }

    /**
     * Set the data as being invalid to draw.
     * @param data data that is invalid to draw
     */
    public void setInvalid(final MapData data)
    {
        //
    }

    /**
     * Adds a data representation of the node. This will not yet be drawn until the data object itself tells the map it is valid
     * to be drawn.
     * @param node node of element to draw
     */
    private void add(final XsdTreeNode node)
    {
        MapData data;
        if (this.datas.containsKey(node))
        {
            return; // activated choice
        }
        // A node can be added again after it was deactivated by an undo, or when an option is selected again. Its listeners
        // are retained while the node remains part of the data structure, but register here as a safeguard for re-adding.
        registerTypeNodeListeners(node);
        if (node.getPathString().equals(XsdPaths.NODE) || node.getPathString().equals(XsdPaths.CENTROID))
        {
            data = new MapNodeData(this, node, this.editor);
            // EdtQueue.invokeLater(() ->
            // {
            for (MapLinkData linkData : this.links.keySet())
            {
                linkData.update();
            }
            // });
        }
        else if (node.getPathString().equals(XsdPaths.LINK) || node.getPathString().equals(XsdPaths.CONNECTOR))
        {
            MapLinkData linkData = new MapLinkData(this, node, this.editor);
            data = linkData;
            this.links.put(linkData, null);
            // EdtQueue.invokeLater(() ->
            // {
            for (MapData d : this.datas.values())
            {
                if (d instanceof MapLaneBasedObjectData)
                {
                    d.update();
                }
            }
            // });
        }
        else if (node.getPathString().equals(XsdPaths.TRAFFIC_LIGHT))
        {
            MapTrafficLightData trafficLightData = new MapTrafficLightData(this, node, this.editor);
            data = trafficLightData;
        }
        else if (node.getPathString().equals(XsdPaths.SINK))
        {
            MapSinkData sinkData = new MapSinkData(this, node, this.editor);
            data = sinkData;
        }
        else if (node.getPathString().equals(XsdPaths.GENERATOR) || node.getPathString().equals(XsdPaths.LIST_GENERATOR))
        {
            MapGeneratorData generatorData = new MapGeneratorData(this, node, this.editor);
            data = generatorData;
        }
        else
        {
            throw new UnsupportedOperationException("Node cannot be added by the map editor.");
        }
        data.update();
        data.addListener((e) -> this.updater.update(), MapData.MAP_DATA_CHANGED);
        this.datas.put(node, data);
    }

    /**
     * Remove the drawing data pertaining to the node.
     * @param node node
     */
    private void remove(final XsdTreeNode node)
    {
        // Listeners are not unregistered here. A node can be deactivated by an undo, or replaced as a choice option, while
        // it remains part of the data structure and can later be activated or selected again. Listeners are unregistered
        // when the node is actually removed (nodeRemovedEvent), or when a new file is loaded (newFileEvent).
        if (node.getPathString().equals(XsdPaths.LINK) || node.getPathString().equals(XsdPaths.CONNECTOR))
        {
            Iterator<MapLinkData> it = this.links.keySet().iterator();
            while (it.hasNext())
            {
                MapLinkData link = it.next();
                if (link.getNode().equals(node))
                {
                    it.remove();
                    break;
                }
            }
        }
        MapData data = this.datas.remove(node);
        if (data != null)
        {
            data.destroy();
        }
        removeAnimation(this.animations.remove(node));
    }

    /**
     * Registers listeners on a type node and tracks the registration for deterministic cleanup.
     * @param node type node
     */
    private void registerTypeNodeListeners(final XsdTreeNode node)
    {
        if (this.listenedTypeNodes.add(node))
        {
            node.addListener(this, XsdTreeNode.ACTIVATION_CHANGED, ReferenceType.WEAK);
            node.addListener(this, XsdTreeNode.OPTION_CHANGED, ReferenceType.WEAK);
        }
    }

    /**
     * Unregisters listeners from a type node if they were previously registered.
     * @param node type node
     */
    private void unregisterTypeNodeListeners(final XsdTreeNode node)
    {
        if (node != null && this.listenedTypeNodes.remove(node))
        {
            node.removeListener(this, XsdTreeNode.ACTIVATION_CHANGED);
            node.removeListener(this, XsdTreeNode.OPTION_CHANGED);
        }
    }

    /**
     * Reinitialize animation on object who's animator stores static information that depends on something that was changed.
     * This will create a new animation object. Only data objects that know their animations have static data, should call this.
     * And only when information changed on which the static data depends.
     * @param node node
     */
    public void reinitialize(final XsdTreeNode node)
    {
        remove(node);
        add(node);
    }

    /**
     * Returns the map data of the given XSD node.
     * @param node node
     * @return map data of the given XSD node, empty if no such data
     */
    public Optional<MapData> getData(final XsdTreeNode node)
    {
        return Optional.ofNullable(this.datas.get(node));
    }

    /**
     * Perform action on each map data object.
     * @param mapDataConsumer map data consumer
     */
    public void forEachMapData(final Consumer<MapData> mapDataConsumer)
    {
        this.datas.values().forEach(mapDataConsumer);
    }

    /**
     * Add defined road layout.
     * @param node node of the defined road layout
     */
    private void addRoadLayout(final XsdTreeNode node)
    {
        RoadLayoutListener roadLayoutListener = getRoadLayoutListener(node);
        if (roadLayoutListener == null)
        {
            return;
        }
        notifyRoadLayoutListenerChanged(node);
        this.dirtyRoadLayoutIcons.add(node);
        this.roadLayoutUpdate.request();
    }

    /**
     * Remove defined road layout.
     * @param node node of the defined road layout
     */
    private void removeRoadLayout(final XsdTreeNode node)
    {
        RoadLayoutListener roadLayoutListener = this.roadLayoutListeners.remove(node);
        this.roadLayoutIcons.remove(node);
        this.dirtyRoadLayoutIcons.remove(node);
        if (roadLayoutListener != null)
        {
            roadLayoutListener.destroy();
        }
        notifyRoadLayoutListenerChanged(node);
        this.roadLayoutUpdate.request();
    }

    /**
     * Ensures a road layout listener exists for the given defined road layout node.
     * @param node defined road-layout node
     * @return road-layout listener, or {@code null} when the node is not a defined road layout
     */
    RoadLayoutListener getRoadLayoutListener(final XsdTreeNode node)
    {
        if (node == null || !XsdPaths.DEFINED_ROADLAYOUT.equals(node.getPathString()))
        {
            return null;
        }
        RoadLayoutListener listener = this.roadLayoutListeners.get(node);
        if (listener == null)
        {
            listener = new RoadLayoutListener(node, this, this.editor.getEval());
            this.roadLayoutListeners.put(node, listener);
            listener.addListener(this.roadLayoutIconListener, SubtreeListener.CHANGE_EVENT);
        }
        return listener;
    }

    /**
     * Notifies links that map-level road-layout listener availability changed for a defined road layout.
     * @param node defined road-layout node
     */
    private void notifyRoadLayoutListenerChanged(final XsdTreeNode node)
    {
        fireEvent(ROADLAYOUT_AVAILABILITY_CHANGED, node);
    }

    /**
     * Notifies links that StripeType availability changed.
     * @param node StripeType node
     */
    private void notifyStripeTypeAvailabilityChanged(final XsdTreeNode node)
    {
        fireEvent(STRIPETYPE_AVAILABILITY_CHANGED, node);
    }

    /**
     * Initializes the network-level flattener listener for the active file.
     */
    private void initializeNetworkFlattenerListener()
    {
        XsdTreeNode networkNode = getNetworkNode();
        if (networkNode != null && networkNode.hasChild("Flattener"))
        {
            if (this.networkFlattenerListener != null)
            {
                this.networkFlattenerListener.destroy();
            }
            this.networkFlattenerListener =
                    new FlattenerListener(networkNode.getFirstChild("Flattener"), this.editor.getEval());
        }
    }

    /**
     * Returns the network level flattener listener, or {@code null} if no flattener is defined (or was removed).
     * @return network level flattener listener
     */
    FlattenerListener getNetworkFlattenerListener()
    {
        if (this.networkFlattenerListener == null)
        {
            initializeNetworkFlattenerListener();
        }
        return this.networkFlattenerListener;
    }

    /**
     * Notifies links that network-level flattener listener availability changed.
     */
    private void notifyNetworkFlattenerListenerChanged()
    {
        fireEvent(NETWORK_FLATTENER_AVAILABILITY_CHANGED, null);
    }

    /**
     * Notifies map listeners that link geometry was recalculated.
     * @param node link node with recalculated geometry
     */
    void notifyLinkGeometryChanged(final XsdTreeNode node)
    {
        fireEvent(LINK_GEOMETRY_CHANGED, node);
    }

    @Override
    public EventListenerMap getEventListenerMap()
    {
        return this.eventMap;
    }

    /**
     * Remove animation.
     * @param animation animation to remove
     */
    public void removeAnimation(final Renderable2d<?> animation)
    {
        if (animation != null)
        {
            this.visualizationPanel.objectRemoved(animation);
            animation.destroy(this.contextualized);
        }
    }

    /**
     * Returns the context.
     * @return context
     */
    public Contextualized getContextualized()
    {
        return this.contextualized;
    }

    /**
     * Returns whether map add mode is selected.
     * @return whether map add mode is selected
     */
    public boolean isAddMode()
    {
        return this.addModeButton.isSelected();
    }

    /**
     * Returns whether centroid mode is selected.
     * @return whether centroid mode is selected
     */
    public boolean isCentroidMode()
    {
        return this.centroidModeButton.isSelected();
    }

    /**
     * Returns whether map auto fix mode is selected.
     * @return whether map auto fix mode is selected
     */
    public boolean isAutoFixMode()
    {
        return this.autoFixButton.isSelected();
    }

    /**
     * Returns the selected default shape.
     * @return selected default shape, or {@code null}
     */
    public String getDefaultShape()
    {
        return (String) this.defaultShape.getSelectedItem();
    }

    /**
     * Returns the selected default road layout.
     * @return selected default road layout, or {@code null}
     */
    public String getDefaultRoadLayout()
    {
        return (String) this.defaultRoadLayout.getSelectedItem();
    }

    /**
     * Returns the selected default link type.
     * @return selected default link type, or {@code null}
     */
    public String getDefaultLinkType()
    {
        return (String) this.defaultLinkType.getSelectedItem();
    }

    /**
     * Returns the Network node in the current document.
     * @return Network node, or {@code null} if there is no document
     */
    public XsdTreeNode getNetworkNode()
    {
        return this.root == null || !this.root.hasChild("Network") ? null : this.root.getFirstChild("Network");
    }

    /**
     * Adds a temporary renderable to the visualization panel.
     * @param animation renderable
     */
    public void addAnimation(final Renderable2d<?> animation)
    {
        this.visualizationPanel.objectAdded(animation);
        this.updater.update();
    }

    /**
     * Update via updater. The updater will collect multiple updates in to a single update.
     */
    public void update()
    {
        this.updater.update();
    }

    /**
     * Returns the visualization panel.
     * @return visualization panel
     */
    public MapVisualizationPanel getPanel()
    {
        return this.visualizationPanel;
    }

    /**
     * Returns the network level flattener, or a 64 segment flattener of none specified.
     * @return flattener
     */
    public CurveFlattener getNetworkFlattener()
    {
        if (this.networkFlattenerListener != null)
        {
            CurveFlattener flattener = this.networkFlattenerListener.getData();
            if (flattener != null)
            {
                return flattener; // otherwise, return default
            }
        }
        return new CurveFlattener(64);
    }

    /**
     * Returns the world coordinate of a screen point, snapped to the grid if snapping is enabled in the settings.
     * @param screenPoint screen point
     * @return world coordinate of the screen point, snapped to the grid if snapping is enabled in the settings
     */
    public Point2d getSnappedWorldCoordinate(final Point2D screenPoint)
    {
        Point2d world =
                getPanel().getRenderableScale().getWorldCoordinates(screenPoint, getPanel().getExtent(), getPanel().getSize());
        return this.inputListener.snapPointToGridForAction(world);
    }

    /**
     * Returns the map of synchronizable stripes, not a safe copy.
     * @return map of synchronizable stripes
     */
    public Map<MapStripeData, SynchronizableMapStripe> getSynchronizableStripes()
    {
        return this.synStripes;
    }

    /**
     * Schedules synchronization of all stripes. Synchronization is performed in a later event so that all links that are being
     * rebuilt have settled, e.g. after a node is dragged, such that synchronization uses final stripe geometry and offsets.
     */
    public void scheduleStripeSynchronization()
    {
        this.stripeSynchronization.request();
    }

    /**
     * Resets all dash offsets to their defined value, and synchronizes all stripes. Resetting is required as a stripe that
     * becomes an anchor (e.g. when an extra upstream link is created at a merge) may still have an offset from an earlier
     * synchronization, while an anchor should keep its defined offset.
     */
    private void synchronizeStripes()
    {
        for (SynchronizableMapStripe stripe : this.synStripes.values())
        {
            stripe.resetDashOffset();
        }
        StripeSynchronization.synchronize(new LinkedHashMap<>(this.synStripes));
    }

    /**
     * Schedules clearing of cached lane connection information on all links.
     */
    public void scheduleLaneConnectionCacheClear()
    {
        this.laneConnectionCacheClear.request();
    }

    /**
     * Clears cached lane connection information on all links.
     */
    private void clearLaneConnectionCaches()
    {
        for (MapData data : this.datas.values())
        {
            if (data instanceof MapLinkData linkData)
            {
                linkData.clearLaneConnectionCache();
            }
        }
    }

    /**
     * Event producer that fires an update animation event.
     */
    public static class MapUpdater extends LocalEventProducer
    {

        /** Whether an update is currently queued. */
        private final AtomicBoolean updateQueued = new AtomicBoolean();

        /**
         * Constructor.
         */
        public MapUpdater()
        {
            //
        }

        /**
         * Fire update animation event.
         */
        public void update()
        {
            if (!this.updateQueued.compareAndSet(false, true))
            {
                return;
            }
            EdtQueue.invokeLater(new EdtQueue.DiscardableRunnable()
            {
                @Override
                public void run()
                {
                    try
                    {
                        fireEvent(AnimatorInterface.UPDATE_ANIMATION_EVENT);
                    }
                    finally
                    {
                        MapUpdater.this.updateQueued.set(false);
                    }
                }

                @Override
                public void discard()
                {
                    MapUpdater.this.updateQueued.set(false);
                }
            });
        }
    }

}
