package com.leavedesk.employee.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongFunction;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("REQ-EMP-04")
class ManagerRulesTest {

    /** Employee id → manager id; employees missing from the map have no manager. */
    private static LongFunction<Long> chain(long... pairs) {
        Map<Long, Long> managers = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            managers.put(pairs[i], pairs[i + 1]);
        }
        return managers::get;
    }

    @Test
    void aManagerOutsideTheEmployeesTeamIsFine() {
        assertThat(ManagerRules.createsCycle(1, 2, chain())).isFalse();
        assertThat(ManagerRules.createsCycle(1, 2, chain(2, 3, 3, 4))).isFalse();
    }

    @Test
    void aDirectReportCannotBecomeTheManager() {
        assertThat(ManagerRules.createsCycle(1, 2, chain(2, 1))).isTrue();
    }

    @Test
    void anIndirectReportCannotBecomeTheManager() {
        assertThat(ManagerRules.createsCycle(1, 4, chain(4, 3, 3, 2, 2, 1))).isTrue();
    }

    @Test
    void theEmployeeThemselvesIsACycle() {
        assertThat(ManagerRules.createsCycle(1, 1, chain())).isTrue();
    }

    @Test
    void anUnrelatedLoopHigherUpEndsTheWalkInsteadOfHanging() {
        assertThat(ManagerRules.createsCycle(1, 2, chain(2, 3, 3, 4, 4, 3))).isFalse();
    }

    @Test
    void aLoopThroughTheEmployeeIsFoundEvenAfterManySteps() {
        LongFunction<Long> longChain = id -> id < 50 ? id + 1 : 1L;
        assertThat(ManagerRules.createsCycle(1, 2, longChain)).isTrue();
    }
}
