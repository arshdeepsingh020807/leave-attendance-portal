package com.leavedesk.user;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.support.TestData.Person;

@Tag("REQ-RBAC-01")
class RoleMatrixIT extends SignedInIntegrationTest {

    @Test
    void listsEveryRoleWithItsPermissionsAndActiveUserCount() throws Exception {
        var department = data.department("ENG", "Engineering");
        Person admin = data.employee(department, null, Role.ADMIN);
        data.employee(department, null, Role.MANAGER);
        data.deactivate(data.employee(department, null, Role.MANAGER));

        mvc.perform(get("/api/roles").with(signedIn(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[*].code", contains("EMPLOYEE", "MANAGER", "HR", "ADMIN")))
                .andExpect(jsonPath("$.roles[0].userCount").value(2))
                .andExpect(jsonPath("$.roles[1].name").value("Manager"))
                .andExpect(jsonPath("$.roles[1].userCount").value(1))
                .andExpect(jsonPath("$.roles[1].permissions[*].code",
                        contains("LEAVE_APPROVE_MANAGER", "REPORT_TEAM", "TEAM_VIEW")))
                .andExpect(jsonPath("$.roles[1].permissions[0].description")
                        .value("Approve or reject leave requests from direct reports"))
                .andExpect(jsonPath("$.roles[3].permissions", hasSize(9)))
                .andExpect(jsonPath("$.permissions", hasSize(Permission.values().length)));
    }

    @Test
    void roleAssignersWithoutAccountManagementMayAlsoRead() throws Exception {
        Person person = data.employee(data.department("ENG", "Engineering"), null);
        AuthenticatedUser assigner = new AuthenticatedUser(person.userId(), person.employeeId(), person.email(),
                "Assigner", Set.of(Role.EMPLOYEE), Set.of(Permission.ROLE_ASSIGN), true, null);
        mvc.perform(get("/api/roles").with(as(assigner))).andExpect(status().isOk());
    }
}
