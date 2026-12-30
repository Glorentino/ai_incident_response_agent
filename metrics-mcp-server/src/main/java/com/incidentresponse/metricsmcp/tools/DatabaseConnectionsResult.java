package com.incidentresponse.metricsmcp.tools;

import java.util.List;

public record DatabaseConnectionsResult(String service, int minutes, List<PoolStatus> pools, String summary) {
}
