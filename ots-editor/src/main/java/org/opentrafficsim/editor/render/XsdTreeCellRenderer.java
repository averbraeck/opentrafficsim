package org.opentrafficsim.editor.render;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

import javax.swing.Icon;
import javax.swing.JTree;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.tree.DefaultTreeCellRenderer;

import org.opentrafficsim.animation.data.util.IconUtil;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeUtil;
import org.opentrafficsim.editor.XsdTreeTableModel;

/**
 * Renderer for the nodes in the tree.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class XsdTreeCellRenderer extends DefaultTreeCellRenderer
{

    /** Serialization version UID. */
    private static final long serialVersionUID = 20230221L;

    /** Number of pixels between icons when they are combined. */
    private static final int ICON_MARGIN = 3;

    /** Empty border for re-use. */
    private static final Border EMPTY_BORDER = new EmptyBorder(0, 0, 0, 0);

    /** Editor. */
    private final OtsEditor editor;

    /** Image for nodes with a consumer, typically an editor. */
    private final Image consumer;

    /** Image for nodes with a description. */
    private final Image description;

    /** Icon for option nodes, indicating a drop-down can be show. */
    private final Image dropdown;

    /** Foreground color for active nodes. */
    private final Color tableForegroundColor;

    /** Background color for the choice header. */
    private final Color choiceBackgroundColor;

    /** Border for the choice header. */
    private final Border choiceBorder;

    /** Cache of icons combined with the consumer, description and/or drop-down images. */
    private final Map<Icon, Icon[]> combinedIcons = new IdentityHashMap<>();

    /**
     * Constructor. Loads icons.
     * @param editor editor.
     * @throws IOException if an icon could not be loaded from resources.
     */
    public XsdTreeCellRenderer(final OtsEditor editor) throws IOException
    {
        this.editor = editor;
        this.consumer = IconUtil.asImage("Application24.png").getScaledInstance(12, 12, Image.SCALE_SMOOTH);
        this.description = IconUtil.asImage("Information24.png").getScaledInstance(12, 12, Image.SCALE_SMOOTH);
        this.dropdown = IconUtil.asImage("Dropdown24.png").getScaledInstance(16, 16, Image.SCALE_SMOOTH);
        this.tableForegroundColor = UIManager.getColor("Table.foreground");
        this.choiceBackgroundColor = new Color(UIManager.getColor("Panel.background").getRGB()); // ColorUIResource is ignored
        this.choiceBorder = new LineBorder(UIManager.getColor("Menu.acceleratorForeground"), 1, false);

        this.leafIcon = IconUtil.of("File24.png").imageSize(16, 16).get();
        this.openIcon = IconUtil.of("FolderOpen24.png").imageSize(16, 16).get();
        this.closedIcon = IconUtil.of("Folder24.png").imageSize(16, 16).get();
    }

    @Override
    public Component getTreeCellRendererComponent(final JTree tree, final Object value, final boolean selected,
            final boolean expanded, final boolean leaf, final int row, final boolean hasFocus)
    {
        super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
        XsdTreeNode node = (XsdTreeNode) value;
        XsdTreeTableModel model = (XsdTreeTableModel) tree.getModel();
        String filter = model.getActiveFilterText();
        String filterColumn = model.getFilterColumn();
        setText(toHighlightedString(node, "Item".equals(filterColumn) ? filter : null));
        Optional<Icon> customIcon = this.editor.getCustomIcon(node.getPathString());
        if (customIcon.isPresent())
        {
            setIcon(customIcon.get());
        }
        boolean hasConsumer = node.hasConsumer();
        boolean hasDescription = node.getDescription().isPresent();
        boolean hasDropdown = filter == null && node.isChoice() && !node.isIncluded()
                && !node.equals(((XsdTreeTableModel) tree.getModel()).getRoot());
        if (hasConsumer || hasDescription || hasDropdown)
        {
            setIcon(combinedIcon(getIcon(), hasConsumer, hasDescription, hasDropdown));
        }
        if (node.isActive())
        {
            if (node.isIncluded())
            {
                setForeground(OtsEditor.getInactiveColor());
            }
            else
            {
                setForeground(this.tableForegroundColor);
            }
            if (node.equals(this.editor.getChoiceNode()))
            {
                // draws cell to mimic header bar above choice menu
                setOpaque(true);
                setBackground(this.choiceBackgroundColor);
                setBorder(this.choiceBorder);
            }
            else
            {
                if (node.isValid())
                {
                    if (node.hasExpression())
                    {
                        setOpaque(true);
                        setBackground(OtsEditor.getExpressionColor());
                    }
                    else
                    {
                        setOpaque(false);
                    }
                }
                else
                {
                    setOpaque(true);
                    setBackground(OtsEditor.getInvalidColor());
                }
                setBorder(EMPTY_BORDER);
            }
        }
        else
        {
            setOpaque(false);
            setForeground(OtsEditor.getInactiveColor());
            setBorder(EMPTY_BORDER);
        }
        return this;
    }

    /**
     * Returns the short string, appended with any additional information on id and optional string function, of the node. This
     * is returned as HTML notation that colors information of string functions, and that emphasizes the filter string. The
     * filter is matched against the same text as {@link XsdTreeNode#toString()}, so that the highlighted part is consistent
     * with the node visibility determined by the tree model. If the match is within the string-function part, that part is
     * still colored.
     * @param node node
     * @param filter filter string, parts that match this will be bold, may be {@code null}
     * @return short string, appended with any additional information on id and optional string function
     */
    public static String toHighlightedString(final XsdTreeNode node, final String filter)
    {
        String shortString = node.getShortString();
        if (!node.isActive())
        {
            return toHtml(shortString, filter, -1, -1);
        }
        String id = null;
        if (node.isIdentifiable())
        {
            String value = node.getId();
            if (value != null && !value.isEmpty())
            {
                id = value;
            }
        }
        Optional<String> stringFunction = node.getStringFunctionString();
        if (id == null && stringFunction.isEmpty())
        {
            return toHtml(shortString, filter, -1, -1);
        }
        StringBuilder text = new StringBuilder(shortString);
        if (id != null)
        {
            text.append(XsdTreeNodeUtil.THIN_SPACE).append(id);
        }
        int colorStart = -1;
        int colorEnd = -1;
        if (stringFunction.isPresent())
        {
            text.append(XsdTreeNodeUtil.THIN_SPACE);
            colorStart = text.length();
            text.append('(').append(stringFunction.get()).append(')');
            colorEnd = text.length();
        }
        String fullText = text.toString();
        return toHtml(fullText, filter, colorStart, colorEnd);
    }

    /**
     * Returns the text as plain text, or as HTML when a match is bolded, the string-function part is colored, or the text
     * contains characters that must be escaped.
     * @param text full text
     * @param filter filter string, parts that match this will be bold, may be {@code null}
     * @param colorStart start of the part to color, or -1 for no colored part
     * @param colorEnd end of the part to color, or -1 for no colored part
     * @return text, optionally as HTML
     */
    private static String toHtml(final String text, final String filter, final int colorStart, final int colorEnd)
    {
        int[] boldRange = filterRange(text, filter);
        if (boldRange == null && colorStart < 0 && firstHtmlSpecial(text) < 0)
        {
            return text;
        }
        String color = colorStart < 0 ? null : colorHex(OtsEditor.getInactiveColor());
        StringBuilder html = new StringBuilder(text.length() + 32).append("<html>");
        int length = text.length();
        int index = 0;
        while (index < length)
        {
            boolean bold = isInRange(boldRange, index);
            boolean colored = isInColorRange(colorStart, colorEnd, index);
            int end = index + 1;
            while (end < length && isInRange(boldRange, end) == bold && isInColorRange(colorStart, colorEnd, end) == colored)
            {
                end++;
            }
            if (colored)
            {
                html.append("<span style='color:#").append(color).append("'>");
            }
            if (bold)
            {
                html.append("<b>");
            }
            appendEscaped(html, text, index, end);
            if (bold)
            {
                html.append("</b>");
            }
            if (colored)
            {
                html.append("</span>");
            }
            index = end;
        }
        return html.append("</html>").toString();
    }

    /**
     * Returns whether the index is within the range.
     * @param range range, may be {@code null}
     * @param index index
     * @return whether the index is within the range
     */
    private static boolean isInRange(final int[] range, final int index)
    {
        return range != null && index >= range[0] && index < range[1];
    }

    /**
     * Returns whether the index is within the colored part.
     * @param colorStart start of the colored part, or -1 for no colored part
     * @param colorEnd end of the colored part, or -1 for no colored part
     * @param index index
     * @return whether the index is within the colored part
     */
    private static boolean isInColorRange(final int colorStart, final int colorEnd, final int index)
    {
        return colorStart >= 0 && index >= colorStart && index < colorEnd;
    }

    /**
     * Returns the RGB value of the given color as six hexadecimal digits.
     * @param color color
     * @return RGB value as six hexadecimal digits
     */
    private static String colorHex(final Color color)
    {
        String hex = Integer.toHexString(color.getRGB() & 0xFFFFFF);
        return "000000".substring(hex.length()) + hex;
    }

    /**
     * Returns the index of the first HTML-sensitive character in the text, or -1 if there is none.
     * @param text text
     * @return index of the first HTML-sensitive character in the text, or -1 if there is none
     */
    private static int firstHtmlSpecial(final String text)
    {
        for (int index = 0; index < text.length(); index++)
        {
            char character = text.charAt(index);
            if (character == '&' || character == '<' || character == '>' || character == '"')
            {
                return index;
            }
        }
        return -1;
    }

    /**
     * Appends the text between the start and end index, with HTML-sensitive characters escaped.
     * @param target target builder
     * @param text text
     * @param start start index
     * @param end end index
     */
    private static void appendEscaped(final StringBuilder target, final String text, final int start, final int end)
    {
        for (int index = start; index < end; index++)
        {
            char character = text.charAt(index);
            switch (character)
            {
                case '&' -> target.append("&amp;");
                case '<' -> target.append("&lt;");
                case '>' -> target.append("&gt;");
                case '"' -> target.append("&quot;");
                default -> target.append(character);
            }
        }
    }

    /**
     * Returns start/end indices in the original label for the first filter match, or {@code null} if there is no match.
     * @param label label to search in
     * @param filter normalized lower-case filter text, may be {@code null}
     * @return start/end indices in the original label for the first filter match, or {@code null} if there is no match
     */
    private static int[] filterRange(final String label, final String filter)
    {
        if (filter == null || filter.isEmpty())
        {
            return null;
        }
        int[] range = indexOfFilter(label, filter, false);
        return range != null ? range : indexOfFilter(label, filter, true);
    }

    /**
     * Searches for the filter in the label, optionally treating thin spaces as regular spaces. Thin spaces are otherwise
     * ignored. Matching is case-insensitive.
     * @param label label to search in
     * @param filter normalized lower-case filter text
     * @param thinAsSpace whether thin spaces should be treated as regular spaces
     * @return start/end indices in the original label, or {@code null} if there is no match
     */
    private static int[] indexOfFilter(final String label, final String filter, final boolean thinAsSpace)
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
                return new int[] {start, labelIndex};
            }
        }
        return null;
    }

    /**
     * Returns an icon with the consumer, description and/or drop-down images appended to the base icon. The result is cached,
     * as creating the combined image is relatively expensive and the visuals are static.
     * @param base base icon
     * @param consumer whether to append the consumer image
     * @param description whether to append the description image
     * @param dropdown whether to append the drop-down image
     * @return base icon with the requested images appended
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    private Icon combinedIcon(final Icon base, final boolean consumer, final boolean description, final boolean dropdown)
    {
        int flags = (consumer ? 1 : 0) | (description ? 2 : 0) | (dropdown ? 4 : 0);
        Icon[] icons = this.combinedIcons.computeIfAbsent(base, b -> new Icon[8]);
        Icon combined = icons[flags];
        if (combined == null)
        {
            combined = createCombinedIcon(base, consumer, description, dropdown);
            icons[flags] = combined;
        }
        return combined;
    }

    /**
     * Creates an icon with the consumer, description and/or drop-down images appended to the base icon.
     * @param base base icon
     * @param consumer whether to append the consumer image
     * @param description whether to append the description image
     * @param dropdown whether to append the drop-down image
     * @return base icon with the requested images appended
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    private Icon createCombinedIcon(final Icon base, final boolean consumer, final boolean description, final boolean dropdown)
    {
        Image[] images = new Image[3];
        int count = 0;
        if (consumer)
        {
            images[count++] = this.consumer;
        }
        if (description)
        {
            images[count++] = this.description;
        }
        if (dropdown)
        {
            images[count++] = this.dropdown;
        }
        int width = base.getIconWidth();
        int height = base.getIconHeight();
        for (int index = 0; index < count; index++)
        {
            width += ICON_MARGIN + images[index].getWidth(null);
            height = Math.max(height, images[index].getHeight(null));
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics graphics = image.getGraphics();
        try
        {
            int x = 0;
            base.paintIcon(this, graphics, x, (height - base.getIconHeight()) / 2);
            x += base.getIconWidth();
            for (int index = 0; index < count; index++)
            {
                Image iconImage = images[index];
                x += ICON_MARGIN;
                graphics.drawImage(iconImage, x, (height - iconImage.getHeight(null)) / 2, null);
                x += iconImage.getWidth(null);
            }
        }
        finally
        {
            graphics.dispose();
        }
        return new IconUtil.InterpolatedImageIcon(image);
    }

}
