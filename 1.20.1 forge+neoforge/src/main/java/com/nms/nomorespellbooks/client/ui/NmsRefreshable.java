package com.nms.nomorespellbooks.client.ui;

/**
 * Implemented by our screens so the client tick handler can rebuild them when freshly-synced data
 * arrives. {@code Screen#rebuildWidgets()} is protected, so each screen exposes it via this hook.
 */
public interface NmsRefreshable {
    void nmsRefresh();
}
