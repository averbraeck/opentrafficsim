package org.opentrafficsim.road.gtu.perception.mental.channel;

import org.djutils.exceptions.Throw;

/**
 * This class describes attention over channels, based on task demand per channel. Transition probabilities are based on demand
 * per channel, where drivers are assumed to keep perceiving the same channel by the demand of that channel alone. When total
 * demand is above 1, this means that the probability of switching to another channel is reduced. All transition probabilities
 * together result in an overall steady-state, which describes what fraction of time is spent on what channel.
 * <p>
 * Copyright (c) 2024-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class AttentionMatrix
{

    /** Mental task demand, i.e. desired fraction of time for perception, per channel. */
    private final double[] demand;

    /** Attention, i.e. fraction of time, per channel. */
    private double[] attention;

    /** Anticipation reliance per channel. */
    private double[] anticipationReliance;

    /**
     * Constructor which pre-calculates attention distribution assuming drivers are serial mono-taskers. The probability of
     * staying on a task is the task demand of the task, while the probability of switching is the complement. The task that
     * will then be switched to is selected by weighting them by their task demand. This creates a transition matrix in a Markov
     * chain. The steady-state of this Markov chain is the attention distribution.
     * @param demand level of mental task demand per channel.
     * @throws IllegalArgumentException when a demand value is below 0 or larger than or equal to 1
     */
    public AttentionMatrix(final double[] demand)
    {
        int n = demand.length;
        this.demand = new double[n];
        System.arraycopy(demand, 0, this.demand, 0, n);
        this.attention = new double[n];
        this.anticipationReliance = new double[n];

        double demandSum = 0.0;
        for (int i = 0; i < n; i++)
        {
            Throw.when(demand[i] < 0.0, IllegalArgumentException.class, "Demand must be >= 0");
            Throw.when(demand[i] >= 1.0, IllegalArgumentException.class, "Demand must be < 1");
            demandSum += demand[i];
        }
        if (demandSum == 0.0)
        {
            return;
        }
        if (demandSum <= 1.0)
        {
            this.attention = this.demand;
            return;
        }

        // Analytical solution, see https://github.com/averbraeck/opentrafficsim/issues/351
        double norm = 0.0;
        for (int i = 0; i < n; i++)
        {
            this.attention[i] = demand[i] * (demandSum - demand[i]) / (1.0 - demand[i]);
            norm += this.attention[i];
        }
        // normalize so it sums to 1
        for (int i = 0; i < n; i++)
        {
            this.attention[i] /= norm;
        }

        /*
         * Anticipation reliance per channel is the difference between the steady state (actual proportion of time we perceive a
         * channel) and the desired proportion of time to perceive a channel.
         */
        for (int i = 0; i < n; i++)
        {
            this.anticipationReliance[i] = this.demand[i] - this.attention[i];
        }
    }

    /**
     * Returns the fraction of time that is spent on channel <i>i</i>.
     * @param i index of channel.
     * @return fraction of time that is spent on channel <i>i</i>.
     */
    public double getAttention(final int i)
    {
        return this.attention[i];
    }

    /**
     * Returns the level of anticipation reliance for channel <i>i</i>. This is the fraction of time that is reduced from
     * perceiving channel <i>i</i>, relative to the desired fraction of time to perceive channel <i>i</i>.
     * @param i index of channel.
     * @return level of anticipation reliance for channel <i>i</i>.
     */
    public double getAnticipationReliance(final int i)
    {
        return this.anticipationReliance[i];
    }

    /**
     * Returns the deterioration of channel <i>i</i>. This is the anticipation reliance for channel <i>i</i>, divided by the
     * desired level of attention for channel <i>i</i>. This value is an indication of perception delay for the channel.
     * <p>
     * If demand for the channel is 0, this method returns 1.
     * @param i index of channel.
     * @return fraction of anticipation reliance over desired attention for channel <i>i</i>.
     */
    public double getDeterioration(final int i)
    {
        return this.demand[i] == 0.0 ? 1.0 : this.anticipationReliance[i] / this.demand[i];
    }

}
