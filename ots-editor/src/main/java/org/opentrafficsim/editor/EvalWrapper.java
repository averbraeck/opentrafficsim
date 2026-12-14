package org.opentrafficsim.editor;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import org.djutils.eval.Eval;
import org.djutils.event.Event;
import org.djutils.event.reference.ReferenceType;
import org.djutils.reflection.ClassUtil;
import org.opentrafficsim.base.logger.Logger;
import org.opentrafficsim.editor.decoration.AbstractNodeDecoratorRemove;
import org.opentrafficsim.road.network.factory.xml.CircularDependencyException;
import org.opentrafficsim.road.network.factory.xml.OtsEval;
import org.opentrafficsim.road.network.factory.xml.parser.ScenarioParser;
import org.opentrafficsim.road.network.factory.xml.parser.ScenarioParser.ParameterWrapper;
import org.opentrafficsim.road.network.factory.xml.parser.ScenarioParser.ScenariosWrapper;
import org.opentrafficsim.xml.bindings.ExpressionAdapter;

/**
 * Wraps an evaluator for the editor. Any editor component that has content that depends on evaluation, may listen to this
 * object via the editor and be notified of any change. In particular, changes involve changes in the input parameters. This
 * wrapper makes sure that it returns an evaluator based on the current input parameters and selected scenario in the editor. As
 * {@link Supplier}, it provides the current valid evaluator; listeners can be notified through {@link EvalListener}.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class EvalWrapper extends AbstractNodeDecoratorRemove implements Supplier<Eval>
{

    /** Mask of full class names where type adapters are to be found, depending on node name for %s. */
    private static final String ADAPTER_MASK = "org.opentrafficsim.xml.bindings.%sAdapter";

    /** Whether the evaluator is dirty, i.e. a parameter was added, removed, or changed. */
    private boolean dirty = true;

    /** Whether to suppress a message about an expression being invalid. */
    private boolean suppressInvalidExpressionMessage = false;

    /** Scenario for which the most recent evaluator was returned. */
    private ScenarioWrapper lastScenario;

    /** Last valid evaluator. */
    private Eval eval;

    /** Whether to suppress executing the evaluator. */
    private boolean ignoreEval = false;

    /** List of parameter wrappers for default parameters. */
    private final List<ParameterWrapper> defaultParamaters = new ArrayList<>();

    /** List of parameter wrappers per scenario tree node. */
    private final Map<XsdTreeNode, List<ParameterWrapper>> scenarioParameters = new LinkedHashMap<>();

    /** Parameter wrapper per parameter tree node. */
    private final Map<XsdTreeNode, ParameterWrapper> parameterMap = new LinkedHashMap<>();

    /** Listeners for a dirt evaluator. */
    private final Set<EvalListener> listeners = new LinkedHashSet<>();

    /** Editor. */
    private final OtsEditor editor;

    /** Supplier of the currently selected scenario. */
    private final Supplier<ScenarioWrapper> scenarioSupplier;

    /**
     * Constructor.
     * @param editor editor.
     * @param scenarioSupplier supplier of the currently selected scenario.
     */
    public EvalWrapper(final OtsEditor editor, final Supplier<ScenarioWrapper> scenarioSupplier)
    {
        super(editor, (n) -> true);
        this.editor = editor;
        this.scenarioSupplier = scenarioSupplier;
    }

    @Override
    public Eval get()
    {
        try
        {
            Eval e = getFresh();
            return e == null ? lastValidEval() : e;
        }
        catch (CircularDependencyException ex)
        {
            this.editor.dialogs().showCircularInputParameters(ex.getMessage());
            return lastValidEval();
        }
        catch (RuntimeException ex)
        {
            // some parameters are not valid
            return lastValidEval();
        }
    }

    /**
     * Returns a freshly parsed evaluator for the currently selected scenario. This may be {@code null} if an expression is
     * invalid, and may throw a {@link CircularDependencyException}.
     * @return freshly parsed evaluator, or {@code null} if an expression is invalid.
     */
    public Eval getFresh()
    {
        return parseEval(this.scenarioSupplier.get());
    }

    /**
     * Parses an evaluator for the given scenario.
     * @param scenario selected scenario (of type as listed in drop-down menu).
     * @return expression evaluator.
     */
    private Eval parseEval(final ScenarioWrapper scenario)
    {
        boolean becomesDirty = this.dirty || !Objects.equals(this.lastScenario, scenario);
        if (becomesDirty)
        {
            this.lastScenario = scenario;
            try
            {
                this.eval = ScenarioParser.parseInputParameters(new ScenariosWrapper()
                {
                    @Override
                    public Iterable<ParameterWrapper> getDefaultInputParameters()
                    {
                        return EvalWrapper.this.defaultParamaters;
                    }

                    @Override
                    public Iterable<ParameterWrapper> getScenarioInputParameters()
                    {
                        return scenario == null ? null : EvalWrapper.this.scenarioParameters.get(scenario.scenarioNode());
                    }
                });
            }
            catch (CircularDependencyException ex) // extends RuntimeException so need to catch it explicitly
            {
                throw ex;
            }
            catch (RuntimeException ex)
            {
                if (!this.suppressInvalidExpressionMessage)
                {
                    this.editor.dialogs().showInvalidExpression(ex.getMessage());
                    this.suppressInvalidExpressionMessage = true;
                }
                return null;
            }
            this.suppressInvalidExpressionMessage = false;
            this.dirty = false;
        }
        return this.eval;
    }

    /**
     * Returns the last evaluator that was valid, i.e. did not have a circular dependency between input parameters.
     * @return last valid evaluator.
     */
    private Eval lastValidEval()
    {
        if (this.eval == null)
        {
            return new OtsEval();
        }
        return this.eval;
    }

    @Override
    public void notifyCreated(final XsdTreeNode node)
    {
        if (node.getPathString().equals(XsdPaths.SCENARIO))
        {
            this.scenarioParameters.put(node, new ArrayList<>());
            setDirty();
        }
        else if (node.getPathString().equals(XsdPaths.INPUT_PARAMETERS)
                || node.getPathString().equals(XsdPaths.DEFAULT_INPUT_PARAMETERS))
        {
            node.addListener(this, XsdTreeNode.ACTIVATION_CHANGED, ReferenceType.WEAK);
        }
        // ignore the invisible XsdTreeNode created for an xsd:choice
        else if ((isScenarioInputParameter(node) || isDefaultInputParameter(node)) && !node.getNodeName().equals("xsd:choice"))
        {
            node.addListener(this, XsdTreeNode.ATTRIBUTE_CHANGED, ReferenceType.WEAK);
            node.addListener(this, XsdTreeNode.VALUE_CHANGED, ReferenceType.WEAK);
            node.addListener(this, XsdTreeNode.ACTIVATION_CHANGED, ReferenceType.WEAK);
            registerParameter(node); // node may be valid when its created as part of an undo, so we need to register it if so
            setDirty();
        }
    }

    @Override
    public void notifyRemoved(final XsdTreeNode node)
    {
        if (node.getPathString().equals(XsdPaths.SCENARIO))
        {
            this.scenarioParameters.remove(node);
            setDirty();
        }
        else if (node.getPathString().equals(XsdPaths.INPUT_PARAMETERS)
                || node.getPathString().equals(XsdPaths.DEFAULT_INPUT_PARAMETERS))
        {
            node.removeListener(this, XsdTreeNode.ACTIVATION_CHANGED);
        }
        else if (isDefaultInputParameter(node))
        {
            this.defaultParamaters.remove(this.parameterMap.remove(node));
            node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
            node.removeListener(this, XsdTreeNode.VALUE_CHANGED);
            setDirty();
        }
        else if (isScenarioInputParameter(node))
        {
            this.scenarioParameters.forEach((s, list) -> list.remove(this.parameterMap.remove(node)));
            node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
            node.removeListener(this, XsdTreeNode.VALUE_CHANGED);
            setDirty();
        }
    }

    @Override
    public void notify(final Event event)
    {
        if (event.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED) || event.getType().equals(XsdTreeNode.VALUE_CHANGED))
        {
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            registerParameter(node);
            setDirty();
        }
        else if (event.getType().equals(XsdTreeNode.ACTIVATION_CHANGED))
        {
            Object[] content = (Object[]) event.getContent();
            XsdTreeNode node = (XsdTreeNode) content[0];
            boolean activated = (boolean) content[1];
            if (node.getPathString().equals(XsdPaths.INPUT_PARAMETERS)
                    || node.getPathString().equals(XsdPaths.DEFAULT_INPUT_PARAMETERS))
            {
                // simulate complete creation or removal of all contained input parameter nodes
                if (activated)
                {
                    node.getChildren().forEach((child) -> notifyCreated(child));
                }
                else
                {
                    node.getChildren().forEach((child) -> notifyRemoved(child));
                }
            }
            else if ((isDefaultInputParameter(node) || isScenarioInputParameter(node))
                    && !node.getNodeName().equals("xsd:choice")) // ignore the invisible XsdTreeNode created for an xsd:choice
            {
                if (activated)
                {
                    notifyCreated(node);
                }
                else
                {
                    notifyRemoved(node);
                }
            }
        }
        else
        {
            super.notify(event);
        }
    }

    /**
     * Register the given node as a parameter.
     * @param node node (default or scenario input parameter).
     */
    private void registerParameter(final XsdTreeNode node)
    {
        if (isDefaultInputParameter(node))
        {
            this.defaultParamaters.remove(this.parameterMap.remove(node));
            if (node.isValid())
            {
                ParameterWrapper parameter = wrap(node);
                if (parameter != null)
                {
                    this.parameterMap.put(node, parameter);
                    this.defaultParamaters.add(parameter);
                }
            }
        }
        else if (isScenarioInputParameter(node))
        {
            this.scenarioParameters.forEach((s, list) -> list.remove(this.parameterMap.remove(node)));
            if (node.isValid())
            {
                ParameterWrapper parameter = wrap(node);
                this.parameterMap.put(node, parameter);
                XsdTreeNode scenarioNode = node.getParent().getParent(); // Scenario.InputParameters.Length/Double/etc.
                if (scenarioNode != null)
                {
                    this.scenarioParameters.get(scenarioNode).add(parameter);
                }
            }
        }
    }

    /**
     * Returns whether the node represents a default input parameter.
     * @param node node
     * @return whether the node represents a default input parameter
     */
    private boolean isDefaultInputParameter(final XsdTreeNode node)
    {
        return node.getPathString().startsWith(XsdPaths.DEFAULT_INPUT_PARAMETERS + ".");
    }

    /**
     * Returns whether the node represents a scenario input parameter.
     * @param node node
     * @return whether the node represents a scenario input parameter
     */
    private boolean isScenarioInputParameter(final XsdTreeNode node)
    {
        return node.getPathString().startsWith(XsdPaths.INPUT_PARAMETERS + ".");
    }

    /**
     * Sets whether to suppress executing the evaluator.
     * @param ignoreEval whether to suppress executing the evaluator
     */
    public void setIgnoreEval(final boolean ignoreEval)
    {
        if (this.ignoreEval && !ignoreEval)
        {
            this.ignoreEval = false;
            setDirty();
            return;
        }
        this.ignoreEval = ignoreEval;
    }

    /**
     * Sets the evaluator as being dirty, i.e. some input parameter was added, removed or changed. All listeners are notified.
     */
    public void setDirty()
    {
        if (this.ignoreEval)
        {
            return;
        }
        this.dirty = true;
        // listeners may add or remove listeners while being notified, so iterate over a snapshot and skip removed listeners
        new LinkedHashSet<>(this.listeners).forEach((listener) ->
        {
            if (this.listeners.contains(listener))
            {
                listener.evalChanged();
            }
        });
    }

    /**
     * Adds listener to changes in the evaluator, i.e. added, removed or changed input parameters.
     * @param listener listener.
     */
    public void addListener(final EvalListener listener)
    {
        this.listeners.add(listener);
    }

    /**
     * Removes listener to changes in the evaluator, i.e. added, removed or changed input parameters.
     * @param listener listener.
     */
    public void removeListener(final EvalListener listener)
    {
        this.listeners.remove(listener);
    }

    /**
     * Parameter representation of a node suitable for parsing an {@code Eval}.
     * @param node node, must be a default or scenario input parameter node.
     * @return parameter representation of a node suitable for parsing an {@code Eval}.
     */
    private ParameterWrapper wrap(final XsdTreeNode node)
    {
        try
        {
            Class<?> clazz = Class.forName(String.format(ADAPTER_MASK, node.getNodeName()));
            Constructor<?> constructor = ClassUtil.resolveConstructor(clazz, new Object[0]);
            ExpressionAdapter<?, ?> adapter = (ExpressionAdapter<?, ?>) constructor.newInstance();
            return new ParameterWrapper(node.getId(), adapter.unmarshal(node.getValueOrDefault()));
        }
        catch (Exception e)
        {
            Logger.ots().trace("Unable to wrap node {} as a parameter for Eval.", node);
            return null;
        }
    }

    /**
     * Interface for listeners that need to know when evaluation results may have changed.
     */
    @FunctionalInterface
    public interface EvalListener
    {
        /**
         * Notifies the listener that evaluation results may have changed.
         */
        void evalChanged();
    }

}
