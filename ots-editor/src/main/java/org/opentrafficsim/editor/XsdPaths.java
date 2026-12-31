package org.opentrafficsim.editor;

/**
 * Class where static fields define paths in the XML. This is to provide a central location to implement changes in the XML
 * Schema. Another place where many paths are defined is {@code DefaultDecorator}. Still, many single attribute/child references
 * are defined throughout other classes.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class XsdPaths
{

    /** Definitions path. */
    public static final String DEFINITIONS = "Ots.Definitions";

    /** Defined road layout path. */
    public static final String DEFINED_ROADLAYOUT = DEFINITIONS + ".RoadLayouts.RoadLayout";

    /** Defined link type. */
    public static final String DEFINED_LINKTYPE = DEFINITIONS + ".LinkTypes.LinkType";

    /** Defined lane type. */
    public static final String DEFINED_LANETYPE = DEFINITIONS + ".LaneTypes.LaneType";

    /** Defined stripe type. */
    public static final String DEFINED_STRIPETYPE = DEFINITIONS + ".StripeTypes.StripeType";

    /** Network path. */
    public static final String NETWORK = "Ots.Network";

    /** Network flattener. */
    public static final String NETWORK_FLATTENER = NETWORK + ".Flattener";

    /** Centroid path. */
    public static final String CENTROID = NETWORK + ".Centroid";

    /** Connector path. */
    public static final String CONNECTOR = NETWORK + ".Connector";

    /** Node path. */
    public static final String NODE = NETWORK + ".Node";

    /** Link path. */
    public static final String LINK = NETWORK + ".Link";

    /** Grouped lane-based objects path. */
    public static final String TRAFFIC_LIGHTS = LINK + ".TrafficLights";

    /** Traffic light path. */
    public static final String TRAFFIC_LIGHT = TRAFFIC_LIGHTS + ".TrafficLight";

    /** Traffic light detector path. */
    public static final String TRAFFIC_LIGHT_DETECTOR = TRAFFIC_LIGHT + ".Detector";

    /** Polyline coordinate path. */
    public static final String POLYLINE_COORDINATE = LINK + ".PolyLine.Coordinate";

    /** Road layout path. */
    public static final String LINK_ROADLAYOUT = LINK + ".RoadLayout";

    /** Defined layout path within a link. */
    public static final String LINK_DEFINED_LAYOUT = LINK + ".DefinedLayout";

    /** Lane override path. */
    public static final String LANE_OVERRIDE = LINK + ".LaneOverride";

    /** Stripe override path. */
    public static final String STRIPE_OVERRIDE = LINK + ".StripeOverride";

    /** OD options item path. */
    public static final String OD_OPTIONS_ITEM = "Ots.Demand.OdOptions.OdOptionsItem";

    /** OD options Markov state path. */
    public static final String OD_OPTIONS_ITEM_MARKOV_STATE = OD_OPTIONS_ITEM + ".Markov.State";

    /** Generator path. */
    public static final String GENERATOR = "Ots.Demand.Generator";

    /** List generator path. */
    public static final String LIST_GENERATOR = "Ots.Demand.ListGenerator";

    /** Injection generator arrival path. */
    public static final String DEMAND_INJECTION_ARRIVAL = "Ots.Demand.InjectionGenerator.Arrivals.Arrival";

    /** Sink path. */
    public static final String SINK = "Ots.Demand.Sink";

    /** Correlation path. */
    public static final String CORRELATION = "Ots.Models.Model.ModelParameters.Correlation";

    /** Scenarios path. */
    public static final String SCENARIOS = "Ots.Scenarios";

    /** Default input parameters path. */
    public static final String DEFAULT_INPUT_PARAMETERS = SCENARIOS + ".DefaultInputParameters";

    /** Default string input parameter path. */
    public static final String DEFAULT_INPUT_PARAMETER_STRING = DEFAULT_INPUT_PARAMETERS + ".String";

    /** Scenario path. */
    public static final String SCENARIO = SCENARIOS + ".Scenario";

    /** Input parameters path. */
    public static final String INPUT_PARAMETERS = SCENARIO + ".InputParameters";

    /**
     * Constructor.
     */
    private XsdPaths()
    {
        //
    }

}
