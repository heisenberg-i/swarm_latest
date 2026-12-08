// PURPOSE: Lifecycle of a PLC command independent of reported equipment status.
package com.biopower.model.enums;

public enum PlcCommandState {
    SUBMITTED,
    PUBLISHED,
    PUBLISH_FAILED,
    ACCEPTED,
    EXECUTED,
    /** Legacy alias: status-match acknowledgement treated as executed for v1 gateways. */
    ACKNOWLEDGED,
    REJECTED,
    FAILED,
    TIMED_OUT
}
