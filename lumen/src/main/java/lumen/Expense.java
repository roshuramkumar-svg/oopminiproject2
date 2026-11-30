package lumen;

import java.math.BigDecimal;

// INHERITANCE: An expense extends the shared Item class.
public class Expense extends Item {
    private final BigDecimal amount;
    private final String category;

    // INHERITANCE: Creates an expense with its amount and category.
    public Expense(String title, BigDecimal amount, String category) {
        super(title);
        this.amount = amount;
        this.category = category;
    }

    // EXPENSE: Returns the expense amount.
    public BigDecimal getAmount() {
        return amount;
    }

    // EXPENSE: Returns the expense category.
    public String getCategory() {
        return category;
    }
}
