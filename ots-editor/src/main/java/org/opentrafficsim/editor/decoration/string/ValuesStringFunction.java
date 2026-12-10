package org.opentrafficsim.editor.decoration.string;

import java.util.NoSuchElementException;
import java.util.function.Function;

import org.djutils.exceptions.Throw;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;

/**
 * Generic implementation to enhance the information in nodes as displayed in the tree, by showing a few attribute and/or child
 * values.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class ValuesStringFunction extends AbstractStringFunction
{

    /** Referrals to show in the node name. */
    private final String[] referrals;

    /** Separator between attribute values. */
    private String separator = ", ";

    /**
     * Constructor. Attributes and child values are supported, using the following notation:
     * <ul>
     * <li>@Name: attribute value</li>
     * <li>.Name: child value</li>
     * </ul>
     * @param editor editor
     * @param path path of nodes to register a string function with, used in a {@code String.endsWith()} manner
     * @param referrals referrals to show in the node name
     */
    public ValuesStringFunction(final OtsEditor editor, final String path, final String... referrals)
    {
        super(editor, (node) -> node.getPathString().endsWith(path));
        for (String referral : referrals)
        {
            Throw.when(referral.length() < 2 || (!referral.startsWith(".") && !referral.startsWith("@")),
                    IllegalArgumentException.class, "A referral does not start with '.' or '@'.");
        }
        this.referrals = referrals;
    }

    /**
     * Sets the separator. Default is ", ".
     * @param separator separator between attribute values
     */
    public void setSeparator(final String separator)
    {
        this.separator = separator;
    }

    @Override
    public Function<XsdTreeNode, String> getStringFunction()
    {
        return (node) ->
        {
            // This will usually be a single attribute, and otherwise only a few. StringBuilder overhead probably not worth it.
            String sep = "";
            String out = "";
            for (String referral : ValuesStringFunction.this.referrals)
            {
                String value = null;
                if (referral.startsWith("."))
                {
                    try
                    {
                        XsdTreeNode child = node.getFirstChild(referral.substring(1));
                        if (child.isEditable())
                        {
                            value = child.getValueOrDefault();
                        }
                    }
                    catch (NoSuchElementException ex)
                    {
                        // leave it
                    }
                }
                else
                {
                    value = node.getAttributeValueOrDefault(referral.startsWith("@") ? referral.substring(1) : referral);
                }
                if (value != null && !value.isEmpty())
                {
                    out = out + sep + value;
                    sep = ValuesStringFunction.this.separator;
                }
            }
            return out;
        };
    }

}
