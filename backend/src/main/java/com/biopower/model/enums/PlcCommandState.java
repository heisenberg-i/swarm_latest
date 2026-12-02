// PURPOSE: Lifecycle of a Super Admin PLC command independent of reported equipment status.
package com.biopower.model.enums;

public enum PlcCommandState {
    SUBMITTED,
    PUBLISHED,
    PUBLISH_FAILED,
    ACKNOWLEDGED
}
