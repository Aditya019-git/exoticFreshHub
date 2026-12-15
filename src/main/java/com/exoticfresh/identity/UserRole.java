package com.exoticfresh.identity;

public enum UserRole {
    SUPER_ADMIN,
    ADMIN_EMPLOYEE,
    WAREHOUSE_STAFF,
    DELIVERY_MANAGER,
    DELIVERY_DRIVER,
    CUSTOMER;

    public boolean isStaff() {
        return this != CUSTOMER;
    }

    public boolean canBeCreatedByAdmin() {
        return this == ADMIN_EMPLOYEE
                || this == WAREHOUSE_STAFF
                || this == DELIVERY_MANAGER
                || this == DELIVERY_DRIVER;
    }

    public String displayLabel() {
        return switch (this) {
            case SUPER_ADMIN -> "Super Admin";
            case ADMIN_EMPLOYEE -> "Admin Staff";
            case WAREHOUSE_STAFF -> "Warehouse Staff";
            case DELIVERY_MANAGER -> "Delivery Manager";
            case DELIVERY_DRIVER -> "Fleet Driver";
            case CUSTOMER -> "Customer";
        };
    }
}
