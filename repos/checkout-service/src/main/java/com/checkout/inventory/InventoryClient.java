package com.checkout.inventory;

import java.util.logging.Logger;

/**
 * HTTP client for the inventory-service. Reserves and releases stock slots.
 * In production this calls inventory-service REST API with a timeout of 2s.
 */
public class InventoryClient {

    private static final Logger log = Logger.getLogger(InventoryClient.class.getName());

    private final String baseUrl;

    public InventoryClient(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public boolean reserve(String skuId, int quantity) {
        log.info(String.format("Reserving %d units of SKU %s via %s", quantity, skuId, baseUrl));
        // Production: POST /reserve { skuId, quantity }
        return true;
    }

    public void release(String skuId, int quantity) {
        log.info(String.format("Releasing %d units of SKU %s via %s", quantity, skuId, baseUrl));
        // Production: POST /release { skuId, quantity }
    }
}
