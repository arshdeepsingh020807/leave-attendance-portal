package com.leavedesk.employee.api;

/** A reference to another record by id and display name, such as an employee's department or manager. */
public record NamedRef(long id, String name) {
}
