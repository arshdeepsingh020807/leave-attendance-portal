package com.leavedesk.employee.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

import com.leavedesk.employee.Employee;

/** Directory reads that load each row's account, department and manager in the same query (no N+1). */
interface DirectoryRepository extends Repository<Employee, Long>, JpaSpecificationExecutor<Employee> {

    @Override
    @EntityGraph(attributePaths = {"user", "department", "manager"})
    Page<Employee> findAll(Specification<Employee> specification, Pageable pageable);
}
