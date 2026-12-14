package com.linnea.tradingagent.dto;

import java.util.List;

public record PublishCheckResult(
        String verdict,
        List<Finding> findings,
        String snapshotId,
        long latencyMs,
        boolean degraded
) {
}
