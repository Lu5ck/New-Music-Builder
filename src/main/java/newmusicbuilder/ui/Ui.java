package newmusicbuilder.ui;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionListener;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;

/** Small helpers to build the panels. */
final class Ui {
    private static final int MAX_PRICE_DIGITS = 9;
    private static final int REST = 500;

    private Ui() {}

    static JButton button(String text, String tooltip, ActionListener action) {
        JButton button = new JButton(text);
        button.setToolTipText(tooltip);
        button.addActionListener(action);
        // There are many buttons next to each other, so they should not be wider than their text.
        button.putClientProperty(FlatClientProperties.MINIMUM_WIDTH, 0);
        return button;
    }

    static JCheckBox checkBox(String text, String tooltip, Consumer<Boolean> onClick) {
        JCheckBox box = new JCheckBox(text);
        box.setToolTipText(tooltip);
        box.addActionListener(event -> onClick.accept(box.isSelected()));
        return box;
    }

    /** Components next to each other, in their preferred size. */
    static JPanel row(Component... components) {
        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints rest = new GridBagConstraints();
        rest.gridx = REST;
        rest.weightx = 1;
        panel.add(new JPanel(null), rest);
        append(panel, components);
        return panel;
    }

    /** Adds more components to the end of a row. */
    static void append(JPanel row, Component... components) {
        for (Component component : components) {
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.gridx = row.getComponentCount();
            constraints.insets = new Insets(0, constraints.gridx == 1 ? 0 : 6, 0, 0);
            row.add(component, constraints);
        }
    }

    /** Reports every change of the text, by the user or by the program. */
    static void onChange(JTextField field, Consumer<String> action) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                action.accept(field.getText());
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                action.accept(field.getText());
            }

            @Override
            public void changedUpdate(DocumentEvent event) {}
        });
    }

    static JTextField priceField() {
        JTextField field = new JTextField(5);
        field.putClientProperty("JTextField.placeholderText", "not sold");
        ((AbstractDocument) field.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override
            public void insertString(FilterBypass bypass, int offset, String text, AttributeSet attributes)
                    throws BadLocationException {
                replace(bypass, offset, 0, text, attributes);
            }

            @Override
            public void replace(FilterBypass bypass, int offset, int length, String text, AttributeSet attributes)
                    throws BadLocationException {
                String digits = text == null ? "" : text.replaceAll("[^0-9]", "");
                if (bypass.getDocument().getLength() - length + digits.length() <= MAX_PRICE_DIGITS) {
                    super.replace(bypass, offset, length, digits, attributes);
                }
            }
        });
        return field;
    }

    /** Null means that the item is not sold, which is also what a price of 0 stands for. */
    static Integer parsePrice(String text) {
        int price = text.isEmpty() ? 0 : Integer.parseInt(text);
        return price == 0 ? null : price;
    }

    static String formatPrice(Integer price) {
        return price == null ? "" : price.toString();
    }

    /** Labels on the left, fields on the right. */
    static final class Form extends JPanel {
        private int line;

        Form() {
            super(new GridBagLayout());
        }

        Form add(String label, JComponent field) {
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.gridy = line++;
            constraints.insets = new Insets(4, 8, 4, 4);
            constraints.anchor = GridBagConstraints.LINE_START;
            add(new JLabel(label), constraints);
            constraints.gridx = 1;
            constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL;
            add(field, constraints);
            return this;
        }

        /** Keeps the form at the top when there is more space than it needs. */
        void fillRest() {
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.gridy = line;
            constraints.weighty = 1;
            add(new JPanel(), constraints);
        }
    }
}
