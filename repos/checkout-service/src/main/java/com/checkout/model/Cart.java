package com.checkout.model;

import java.util.List;

public class Cart {

    public static class LineItem {
        private final String skuId;
        private final int quantity;
        private final double unitPrice;
        private final String currency;

        public LineItem(String skuId, int quantity, double unitPrice, String currency) {
            this.skuId = skuId;
            this.quantity = quantity;
            this.unitPrice = unitPrice;
            this.currency = currency;
        }

        public String getSkuId() { return skuId; }
        public int getQuantity() { return quantity; }
        public double getUnitPrice() { return unitPrice; }
        public String getCurrency() { return currency; }
        public double subtotal() { return unitPrice * quantity; }
    }

    private final String orderId;
    private final List<LineItem> items;

    public Cart(String orderId, List<LineItem> items) {
        this.orderId = orderId;
        this.items = List.copyOf(items);
    }

    public String getOrderId() { return orderId; }
    public List<LineItem> getItems() { return items; }

    public double total() {
        return items.stream().mapToDouble(LineItem::subtotal).sum();
    }

    public String currency() {
        if (items.isEmpty()) return "USD";
        return items.get(0).getCurrency();
    }

    public boolean isEmpty() { return items.isEmpty(); }
}
