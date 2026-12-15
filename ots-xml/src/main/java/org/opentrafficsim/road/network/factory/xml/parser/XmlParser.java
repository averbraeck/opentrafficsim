package org.opentrafficsim.road.network.factory.xml.parser;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;

import org.djunits.value.vdouble.scalar.Duration;
import org.djutils.draw.curve.OffsetCurve2d;
import org.djutils.eval.Eval;
import org.djutils.exceptions.Throw;
import org.djutils.io.ResourceResolver;
import org.opentrafficsim.animation.colorer.Colorer;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.base.logger.Logger;
import org.opentrafficsim.base.parameters.ParameterType;
import org.opentrafficsim.core.compatibility.GtuCompatibleInfraType;
import org.opentrafficsim.core.definitions.Definitions;
import org.opentrafficsim.core.distributions.FrequencyAndObject;
import org.opentrafficsim.core.geometry.CurveFlattener;
import org.opentrafficsim.core.gtu.Gtu;
import org.opentrafficsim.core.gtu.GtuException;
import org.opentrafficsim.core.gtu.GtuTemplate;
import org.opentrafficsim.core.idgenerator.IdSupplier;
import org.opentrafficsim.core.network.NetworkException;
import org.opentrafficsim.core.network.route.Route;
import org.opentrafficsim.core.parameters.ParameterFactory;
import org.opentrafficsim.road.gtu.generator.GeneratorPositions.LaneBias;
import org.opentrafficsim.road.gtu.generator.LaneBasedGtuGenerator;
import org.opentrafficsim.road.gtu.generator.characteristics.DefaultLaneBasedGtuCharacteristicsGeneratorOd;
import org.opentrafficsim.road.gtu.strategical.LaneBasedStrategicalPlannerFactory;
import org.opentrafficsim.road.network.RoadNetwork;
import org.opentrafficsim.road.network.factory.xml.XmlParserException;
import org.opentrafficsim.road.network.factory.xml.parser.DefinitionsParser.SpeedLimits;
import org.opentrafficsim.trafficcontrol.TrafficControlException;
import org.opentrafficsim.xml.generated.Demand;
import org.opentrafficsim.xml.generated.ModelType;
import org.opentrafficsim.xml.generated.Network;
import org.opentrafficsim.xml.generated.Ots;
import org.opentrafficsim.xml.generated.RoadLayouts;
import org.opentrafficsim.xml.generated.ScenarioType;
import org.opentrafficsim.xml.generated.StripeType;
import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import nl.tudelft.simulation.dsol.SimRuntimeException;
import nl.tudelft.simulation.dsol.experiment.ExperimentRunControl;
import nl.tudelft.simulation.dsol.experiment.StreamSeedInformation;

/**
 * Parse an XML file for OTS, based on the ots.xsd definition.
 * <p>
 * Copyright (c) 2013-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Alexander Verbraeck
 * @author Wouter Schakel
 */
public final class XmlParser
{

    // TODO: need to expose the Animation contents such that OtsSimulationPanel can be setup

    /** Built-in recognition tag. */
    public static final String BUILTIN = "builtin:";

    /** Road network. */
    private final RoadNetwork network;

    /** Stream with the XML information. */
    private InputStream stream;

    /** Scenario to parse. */
    private String scenario;

    /** Main OTS tag. */
    private Ots ots;

    /** Eval for scenario. */
    private Eval eval;

    /** Parser has built simulation, throw exception when rebuilding. */
    private boolean built;

    /**
     * Constructor.
     * @param network network.
     */
    public XmlParser(final RoadNetwork network)
    {
        this.network = network;
    }

    /**
     * Set resource.
     * @param resource resource.
     * @return this parser for method chaining.
     * @throws IllegalStateException file, URL or stream has already been set.
     * @throws IOException file could not be opened.
     */
    public XmlParser setResource(final String resource) throws IOException
    {
        Throw.when(this.stream != null, IllegalStateException.class, "Invoke only one of setResource() or setStream().");
        this.stream = ResourceResolver.resolve(resource).openStream();
        return this;
    }

    /**
     * Set stream.
     * @param stream stream.
     * @return this parser for method chaining.
     * @throws IllegalStateException file, URL or stream has already been set.
     */
    @SuppressWarnings("hiddenfield")
    public XmlParser setStream(final InputStream stream)
    {
        Throw.when(this.stream != null, IllegalStateException.class, "Invoke only one of setResource() or setStream().");
        this.stream = stream;
        return this;
    }

    /**
     * Set scenario to parse.
     * @param scenario name of scenario to parse.
     * @return this parser for method chaining.
     */
    @SuppressWarnings("hiddenfield")
    public XmlParser setScenario(final String scenario)
    {
        this.scenario = scenario;
        this.ots = null;
        this.eval = null; // depends on selected scenario
        return this;
    }

    /**
     * Build the simulation.
     * @return parse result
     * @throws IllegalStateException if no file, URL or stream has been set
     * @throws JAXBException when the parsing fails
     * @throws URISyntaxException when the filename is not valid
     * @throws NetworkException when the objects cannot be inserted into the network due to inconsistencies
     * @throws XmlParserException when the stripe type cannot be recognized
     * @throws ParserConfigurationException on error with parser configuration
     * @throws SAXException on error creating SAX parser
     * @throws SimRuntimeException in case of simulation problems building the car generator
     * @throws GtuException when construction of the Strategical Planner failed
     * @throws TrafficControlException when construction of a traffic controller fails
     * @throws IOException when construction of a traffic controller fails
     * @throws MalformedURLException when construction of a traffic controller fails
     */
    public ParseResult build()
            throws SimRuntimeException, MalformedURLException, JAXBException, URISyntaxException, NetworkException,
            XmlParserException, SAXException, ParserConfigurationException, GtuException, IOException, TrafficControlException
    {
        checkStreamPresent();
        Throw.when(this.built, IllegalStateException.class,
                "Parser has already built the simulation in to the provided network.");
        this.built = true;
        return build(getOts(), this.network, this.scenario, getEval());
    }

    /**
     * Loads XML tags, or takes it from cache.
     * @return OTS tag
     * @throws JAXBException when the parsing fails
     * @throws SAXException on error creating SAX parser
     * @throws ParserConfigurationException on error with parser configuration
     */
    private Ots getOts() throws JAXBException, SAXException, ParserConfigurationException
    {
        if (this.ots == null)
        {
            this.ots = parseXml(this.stream);
        }
        return this.ots;
    }

    /**
     * Loads {@link Eval} from scenario, or takes it from cache.
     * @return eval
     * @throws JAXBException when the parsing fails
     * @throws SAXException on error creating SAX parser
     * @throws ParserConfigurationException on error with parser configuration
     */
    private Eval getEval() throws JAXBException, SAXException, ParserConfigurationException
    {
        if (this.eval == null)
        {
            this.eval = ScenarioParser.parseInputParameters(getOts().getScenarios(), this.scenario);
        }
        return this.eval;
    }

    /**
     * Returns warmup period. This information is only valid until {@link #setScenario} is invoked.
     * @return warmup period
     * @throws JAXBException when the parsing fails
     * @throws SAXException on error creating SAX parser
     * @throws ParserConfigurationException on error with parser configuration
     * @throws IllegalStateException if no file, URL or stream has been set
     */
    public Duration getWarmupPeriod() throws JAXBException, SAXException, ParserConfigurationException
    {
        checkStreamPresent();
        return getOts().getRun().getWarmupPeriod() == null ? Duration.ZERO : getOts().getRun().getWarmupPeriod().get(getEval());
    }

    /**
     * Returns run length (total simulation time). This information is only valid until {@link #setScenario} is invoked.
     * @return run length
     * @throws JAXBException when the parsing fails
     * @throws SAXException on error creating SAX parser
     * @throws ParserConfigurationException on error with parser configuration
     * @throws IllegalStateException if no file, URL or stream has been set
     */
    public Duration getRunLength() throws JAXBException, SAXException, ParserConfigurationException
    {
        checkStreamPresent();
        return getOts().getRun().getRunLength().get(getEval());
    }

    /**
     * Returns history. This information is only valid until {@link #setScenario} is invoked.
     * @return history
     * @throws JAXBException when the parsing fails
     * @throws SAXException on error creating SAX parser
     * @throws ParserConfigurationException on error with parser configuration
     * @throws IllegalStateException if no file, URL or stream has been set
     */
    public Duration getHistory() throws JAXBException, SAXException, ParserConfigurationException
    {
        checkStreamPresent();
        return getOts().getRun().getHistory() == null ? Duration.ZERO : getOts().getRun().getHistory().get(getEval());
    }

    /**
     * Returns list of scenario names.
     * @return list of scenario names
     * @throws JAXBException when the parsing fails
     * @throws SAXException on error creating SAX parser
     * @throws ParserConfigurationException on error with parser configuration
     * @throws IllegalStateException if no file, URL or stream has been set
     */
    public List<String> getScenarios() throws JAXBException, SAXException, ParserConfigurationException
    {
        checkStreamPresent();
        return getOts().getScenarios().getScenario().stream().map((s) -> s.getId()).collect(Collectors.toList());
    }

    /**
     * Throws exception when no resource was set.
     * @throws IllegalStateException when no resource was set
     */
    private void checkStreamPresent() throws IllegalStateException
    {
        Throw.when(this.stream == null, IllegalStateException.class,
                "Invoke one of setResource() or setStream() before parsing.");
    }

    /**
     * Returns GTU colorers.
     * @return GTU colorers
     * @throws ParserConfigurationException on error with parser configuration
     * @throws SAXException on error creating SAX parser
     * @throws JAXBException when the parsing fails
     * @throws XmlParserException on exception in XML
     */
    public List<Colorer<? super Gtu>> getGtuColorers()
            throws JAXBException, SAXException, ParserConfigurationException, XmlParserException
    {
        checkStreamPresent();
        return AnimationParser.getGtuColorers(getOts().getAnimation(), getEval());
    }

    /**
     * Parse an OTS XML input stream and build an OTS object.
     * @param xmlStream the xml stream
     * @return the constructed OTS object
     * @throws JAXBException when the parsing fails
     * @throws ParserConfigurationException on error with parser configuration
     * @throws SAXException on error creating SAX parser
     */
    private static Ots parseXml(final InputStream xmlStream) throws JAXBException, SAXException, ParserConfigurationException
    {
        Locale locale = Locale.getDefault();
        Locale.setDefault(Locale.US);
        JAXBContext jc = JAXBContext.newInstance(Ots.class);
        Unmarshaller unmarshaller = jc.createUnmarshaller();
        SAXParserFactory spf = SAXParserFactory.newInstance();
        spf.setXIncludeAware(true);
        spf.setNamespaceAware(true);
        spf.setValidating(false);
        XMLReader xmlReader = spf.newSAXParser().getXMLReader();
        xmlReader.setEntityResolver(new DefaultsResolver());
        SAXSource saxSource = new SAXSource(xmlReader, new InputSource(xmlStream));
        Ots result = (Ots) unmarshaller.unmarshal(saxSource);
        Locale.setDefault(locale);
        return result;
    }

    /**
     * Build the network from an OTS object (probably constructed by parsing an OTS XML file; e.g. the parseXML method).
     * @param ots the OTS object
     * @param otsNetwork the network to insert the parsed objects in
     * @param scenario scenario name, may bee {@code null} to use default values.
     * @param eval evaluator as parsed through {@link ScenarioParser#parseInputParameters}
     * @return parse result
     * @throws JAXBException when the parsing fails
     * @throws URISyntaxException when the filename is not valid
     * @throws NetworkException when the objects cannot be inserted into the network due to inconsistencies
     * @throws XmlParserException when the stripe type cannot be recognized
     * @throws ParserConfigurationException on error with parser configuration
     * @throws SAXException on error creating SAX parser
     * @throws SimRuntimeException in case of simulation problems building the car generator
     * @throws GtuException when construction of the Strategical Planner failed
     * @throws TrafficControlException when construction of a traffic controller fails
     * @throws IOException when construction of a traffic controller fails
     * @throws MalformedURLException when construction of a traffic controller fails
     */
    private static ParseResult build(final Ots ots, final RoadNetwork otsNetwork, final String scenario, final Eval eval)
            throws JAXBException, URISyntaxException, NetworkException, XmlParserException, SAXException,
            ParserConfigurationException, SimRuntimeException, GtuException, MalformedURLException, IOException,
            TrafficControlException
    {
        // run
        StreamSeedInformation streamInformation = RunParser.parseStreams(ots.getRun(), eval);
        ExperimentRunControl<Duration> runControl =
                RunParser.parseRun(otsNetwork.getId(), ots.getRun(), streamInformation, otsNetwork.getSimulator(), eval);

        // definitions
        Map<String, StripeType> stripeTags = new LinkedHashMap<>();
        Map<String, RoadLayouts.RoadLayout> roadLayoutTags = new LinkedHashMap<>();
        Map<String, org.opentrafficsim.xml.generated.GtuTemplate> gtuTemplateTags = new LinkedHashMap<>();
        Map<String, LaneBias> laneBiases = new LinkedHashMap<>();
        Map<GtuCompatibleInfraType<?, ?>, SpeedLimits> infraSpeedLimitMap = new LinkedHashMap<>();
        Definitions definitions = DefinitionsParser.parseDefinitions(ots.getDefinitions(), roadLayoutTags, gtuTemplateTags,
                laneBiases, infraSpeedLimitMap, stripeTags, eval);

        // network
        Network network = ots.getNetwork();
        NetworkParser.parseNodes(otsNetwork, network, eval);
        Map<String, OffsetCurve2d> designLines = new LinkedHashMap<>();
        Map<String, CurveFlattener> flatteners = new LinkedHashMap<>();
        NetworkParser.parseLinks(otsNetwork, definitions, network, otsNetwork.getSimulator(), designLines, flatteners, eval);
        NetworkParser.applyRoadLayouts(otsNetwork, definitions, network, roadLayoutTags, infraSpeedLimitMap, designLines,
                flatteners, stripeTags, eval);
        NetworkParser.buildConflicts(otsNetwork, network, eval);

        // routes, generators and sinks
        Demand demand = ots.getDemand();
        if (demand != null)
        {
            DemandParser.parseRoutes(otsNetwork, definitions, demand, eval);
            DemandParser.parseShortestRoutes(otsNetwork, definitions, demand, eval);
            Map<String, List<FrequencyAndObject<Route>>> routeMixMap = DemandParser.parseRouteMix(otsNetwork, demand, eval);
            Map<String, List<FrequencyAndObject<Route>>> shortestRouteMixMap =
                    DemandParser.parseShortestRouteMix(otsNetwork, demand, eval);

            IdSupplier idGenerator = new IdSupplier("");
            List<LaneBasedGtuGenerator> generators = DemandParser.parseGenerators(otsNetwork, definitions, demand,
                    gtuTemplateTags, routeMixMap, shortestRouteMixMap, streamInformation, idGenerator, eval);
            Logger.ots().trace("Created {} generators based on explicit generator definitions", generators.size());
            generators = DemandParser.parseInjectionGenerators(otsNetwork, definitions, demand, gtuTemplateTags, routeMixMap,
                    shortestRouteMixMap, streamInformation, idGenerator, eval);
            // System.out
            // .println("Created " + generators.size() + " generators based on explicit injection generator definitions");
            DemandParser.parseSinks(otsNetwork, demand, definitions, eval);
        }

        // models and parameters
        List<ModelType> models = ots.getModels() == null ? new ArrayList<>() : ots.getModels().getModel();

        Map<String, ParameterType<?>> parameterTypes = new LinkedHashMap<>();
        DefinitionsParser.parseParameterTypes(ots.getDefinitions(), parameterTypes, eval);
        ParameterFactory parameterFactory =
                ModelParser.parseParameters(definitions, models, eval, parameterTypes, streamInformation);
        Map<String, LaneBasedStrategicalPlannerFactory<?>> factories = ModelParser.parseModel(otsNetwork, definitions, models,
                eval, parameterTypes, streamInformation, parameterFactory);
        List<ScenarioType> scenarios = ots.getScenarios() == null ? new ArrayList<>() : ots.getScenarios().getScenario();
        ScenarioType selectedScenario = null;
        for (ScenarioType scenarioItem : scenarios)
        {
            if (scenarioItem.getId().equals(scenario))
            {
                selectedScenario = scenarioItem;
                break;
            }
        }

        Map<String, GtuTemplate> gtuTemplates =
                DefinitionsParser.parseGtuTemplates(definitions, gtuTemplateTags, streamInformation, eval);
        if (demand != null)
        {
            // OD generators
            LaneBasedStrategicalPlannerFactory<?> factory;
            if (selectedScenario != null && selectedScenario.getModel() != null)
            {
                String modelId = selectedScenario.getModel().getId().get(eval);
                Throw.when(!factories.containsKey(modelId), XmlParserException.class,
                        "Scenario refers to model {} but this is not defined.", modelId);
                factory = factories.get(modelId);
            }
            else if (factories.size() == 1)
            {
                // default model as defined by XML
                factory = factories.values().iterator().next();
            }
            else if (factories.size() == 0)
            {
                // default model
                factory = DefaultLaneBasedGtuCharacteristicsGeneratorOd.defaultLmrs(streamInformation.getStream("default"));
            }
            else
            {
                throw new XmlParserException(
                        "Mutliple models defined, but no scenario, or no model within scenario, specifies which to use.");
            }
            List<LaneBasedGtuGenerator> generators = OdParser.parseOd(otsNetwork, definitions, demand,
                    new LinkedHashSet<>(gtuTemplates.values()), laneBiases, factory, streamInformation, selectedScenario, eval);
            Logger.ots().trace("Created {} generators based on origin destination matrices", generators.size());
        }

        // control
        if (ots.getControl() != null)
        {
            ControlParser.parseControl(otsNetwork, otsNetwork.getSimulator(), ots.getControl(), definitions, selectedScenario,
                    eval);
        }

        return new ParseResult(runControl, definitions, gtuTemplates, laneBiases);
    }

    /**
     * Result from parsing.
     * @param runControl run control information
     * @param gtuTemplates GTU templates
     * @param definitions created definitions
     * @param laneBiases lane biases
     */
    public record ParseResult(ExperimentRunControl<Duration> runControl, Definitions definitions,
            Map<String, GtuTemplate> gtuTemplates, Map<String, LaneBias> laneBiases)
    {
    }

    /**
     * DefaultsResolver takes care of locating the defaults include files at the right place.
     */
    private static final class DefaultsResolver implements EntityResolver
    {
        @Override
        public InputSource resolveEntity(final String publicId, final String systemId)
        {
            try
            {
                if (systemId.startsWith(BUILTIN) && systemId.length() > BUILTIN.length())
                {
                    String location = "/xsd/defaults/default_" + systemId.substring(BUILTIN.length()) + ".xml";
                    InputStream stream = ResourceResolver.resolveAsResource(location).openStream();
                    return new InputSource(stream);
                }
                else
                {
                    return new InputSource(ResourceResolver.resolve(systemId).openStream());
                }
            }
            catch (IOException | NoSuchElementException exception)
            {
                throw new OtsRuntimeException("Unable to load " + systemId, exception);
            }
        }
    }

}
