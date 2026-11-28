package com.leavedesk.leave.type;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.leave.type.LeaveTypeDtos.LeaveTypeRequest;
import com.leavedesk.leave.type.LeaveTypeDtos.LeaveTypeResponse;

@Service
public class LeaveTypeService {

    private final LeaveTypeRepository types;
    private final AuditService audit;

    public LeaveTypeService(LeaveTypeRepository types, AuditService audit) {
        this.types = types;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<LeaveTypeResponse> list(boolean includeInactive) {
        List<LeaveType> found = includeInactive ? types.findAllByOrderBySortOrderAscNameAsc()
                : types.findByActiveTrueOrderBySortOrderAscNameAsc();
        return found.stream().map(LeaveTypeResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public LeaveType require(long id) {
        return types.findById(id).orElseThrow(() -> ApiException.notFound("Leave type"));
    }

    @Transactional
    public LeaveTypeResponse create(LeaveTypeRequest body) {
        if (body.code() == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Enter a code.");
        }
        if (types.existsByCode(body.code())) {
            throw new ApiException(ErrorCode.DUPLICATE, "A leave type with this code already exists.");
        }
        if (types.existsByNameIgnoreCase(body.name().trim())) {
            throw new ApiException(ErrorCode.DUPLICATE, "A leave type with this name already exists.");
        }
        requireSingleCompOff(body, null);
        LeaveType type = new LeaveType(body.code(), body.name().trim(), body.compOff());
        apply(type, body);
        types.saveAndFlush(type);
        audit.record(AuditCategory.POLICY, "LEAVE_TYPE_CREATED", "LeaveType", type.getId(),
                "Created leave type " + type.getName(), null, snapshot(type));
        return LeaveTypeResponse.of(type);
    }

    @Transactional
    public LeaveTypeResponse update(long id, LeaveTypeRequest body) {
        LeaveType type = require(id);
        if (body.version() == null || body.version() != type.getVersion()) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        if (body.code() != null && !body.code().equals(type.getCode())) {
            throw ApiException.rule("The code of a leave type cannot be changed.");
        }
        if (!type.getName().equalsIgnoreCase(body.name().trim()) && types.existsByNameIgnoreCase(body.name().trim())) {
            throw new ApiException(ErrorCode.DUPLICATE, "A leave type with this name already exists.");
        }
        requireSingleCompOff(body, type.getId());
        Map<String, Object> before = snapshot(type);
        type.setName(body.name().trim());
        type.setCompOff(body.compOff());
        apply(type, body);
        types.saveAndFlush(type);
        audit.record(AuditCategory.POLICY, "LEAVE_TYPE_UPDATED", "LeaveType", type.getId(),
                "Updated leave type " + type.getName(), before, snapshot(type));
        return LeaveTypeResponse.of(type);
    }

    private void requireSingleCompOff(LeaveTypeRequest body, Long currentId) {
        if (body.compOff() && types.findByCompOffTrue().filter(t -> !t.getId().equals(currentId)).isPresent()) {
            throw new ApiException(ErrorCode.DUPLICATE, "Only one leave type can hold comp-off credits.");
        }
    }

    private static void apply(LeaveType type, LeaveTypeRequest body) {
        type.setDescription(body.description());
        type.setPaid(body.paid());
        type.setRequiresBalance(body.requiresBalance());
        type.setAllowHalfDay(body.allowHalfDay());
        type.setMaxBackdateDays(body.maxBackdateDays());
        type.setMaxConsecutiveDays(body.maxConsecutiveDays());
        type.setColor(body.color());
        type.setActive(body.active());
        type.setSortOrder(body.sortOrder());
    }

    private static Map<String, Object> snapshot(LeaveType type) {
        return Map.of("code", type.getCode(), "name", type.getName(), "paid", type.isPaid(),
                "requiresBalance", type.isRequiresBalance(), "allowHalfDay", type.isAllowHalfDay(),
                "maxBackdateDays", type.getMaxBackdateDays(),
                "maxConsecutiveDays", String.valueOf(type.getMaxConsecutiveDays()), "compOff", type.isCompOff(),
                "active", type.isActive());
    }
}
