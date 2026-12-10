package org.opentrafficsim.editor.decoration.string;

import java.util.function.Function;

import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdPaths;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeUtil;

/**
 * Shows properties of the distributions of a GTU template.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * @author Alexander Verbraeck
 * @author Peter Knoppers
 * @author Wouter Schakel
 */
public class TemplateDistFunction extends AbstractStringFunction
{

    /**
     * Constructor.
     * @param editor editor.
     */
    public TemplateDistFunction(final OtsEditor editor)
    {
        super(editor, (node) -> node.getParent() != null
                && node.getParent().getPathString().equals(XsdPaths.DEFINITIONS + ".GtuTemplates.GtuTemplate"));
    }

    @Override
    public Function<XsdTreeNode, String> getStringFunction()
    {
        return (node) ->
        {
            if (node.getChildCount() < 1)
            {
                return "";
            }
            XsdTreeNode dist = node.getChild(0);
            if (dist.attributeCount() < 1)
            {
                return "";
            }
            String sep = "";
            StringBuilder string = new StringBuilder(dist.getNodeName().replaceAll("[^A-Z]", "")).append("[");
            for (int c = 0; c < dist.attributeCount(); c++)
            {
                string.append(sep);
                String v = dist.getAttributeValueOrDefault(c);
                string.append(v == null ? "" : v);
                sep = "," + XsdTreeNodeUtil.THIN_SPACE;
            }
            string.append("]");
            if (node.attributeCount() > 0)
            {
                String unit = node.getAttributeValueOrDefault(0);
                if (unit != null)
                {
                    string.append(unit);
                }
            }
            return string.toString();
        };
    }

}
