package com.example.CineBook.service.impl;

import com.example.CineBook.common.constant.PositionEnum;
import com.example.CineBook.common.constant.RoleEnum;
import com.example.CineBook.common.dto.response.PageResponse;
import com.example.CineBook.common.exception.BusinessException;
import com.example.CineBook.common.exception.MessageCode;
import com.example.CineBook.dto.employee.EmployeeCreateRequest;
import com.example.CineBook.dto.employee.EmployeeResponse;
import com.example.CineBook.dto.employee.EmployeeSearchDTO;
import com.example.CineBook.dto.employee.EmployeeUpdateRequest;
import com.example.CineBook.dto.sysUser.UserCreateRequest;
import com.example.CineBook.dto.sysUser.UserInfoResponse;
import com.example.CineBook.mapper.EmployeeMapper;
import com.example.CineBook.model.Branch;
import com.example.CineBook.model.Employee;
import com.example.CineBook.model.Position;
import com.example.CineBook.model.SysRole;
import com.example.CineBook.model.SysUser;
import com.example.CineBook.model.SysUserRole;
import com.example.CineBook.repository.irepository.BranchRepository;
import com.example.CineBook.repository.irepository.EmployeeRepository;
import com.example.CineBook.repository.irepository.PositionRepository;
import com.example.CineBook.repository.irepository.SysRoleRepository;
import com.example.CineBook.repository.irepository.SysUserRepository;
import com.example.CineBook.repository.irepository.SysUserRoleRepository;
import com.example.CineBook.service.EmployeeService;
import com.example.CineBook.service.SysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeServiceImpl implements EmployeeService {

    private final EmployeeMapper employeeMapper;
    private final EmployeeRepository employeeRepository;
    private final SysRoleRepository sysRoleRepository;
    private final SysUserService sysUserService;
    private final BranchRepository branchRepository;
    private final PositionRepository positionRepository;
    private final SysUserRepository sysUserRepository;
    private final SysUserRoleRepository sysUserRoleRepository;

    private static final String ROLE_STAFF_CODE = "STAFF";
    private static final String ROLE_MANAGER_CODE = "MANAGER";

    @Override
    @Transactional
    public EmployeeResponse createEmployee(EmployeeCreateRequest request) {

        // 1. Generate employee code
        String generatedCode = generateUniqueEmployeeCode();

        // 2. Validate position
        Position position = positionRepository.findById(request.getPositionId())
                .orElseThrow(() ->
                        new BusinessException(MessageCode.POSITION_NOT_FOUND));

        boolean isBranchManager =
                PositionEnum.BRANCH_MANAGER.name().equals(position.getCode());

        // 3. Validate branch
        Branch branch = null;

        if (request.getBranchId() != null) {
            branch = branchRepository.findById(request.getBranchId())
                    .orElseThrow(() ->
                            new BusinessException(MessageCode.BRANCH_NOT_FOUND));
        }

        // 4. BRANCH_MANAGER bắt buộc phải có branch
        if (isBranchManager && branch == null) {
            throw new BusinessException(
                    MessageCode.BRANCH_REQUIRED_FOR_MANAGER);
        }

        // 5. Nếu là BRANCH_MANAGER thì branch không được có manager
        if (isBranchManager && branch.getManagerId() != null) {
            throw new BusinessException(
                    MessageCode.MANAGER_ALREADY_EXISTS);
        }

        // 6. Find roles
        SysRole staffRole = sysRoleRepository.findByCode(ROLE_STAFF_CODE)
                .orElseThrow(() ->
                        new BusinessException(
                                MessageCode.STAFF_ROLE_NOT_CONFIGURED));

        SysRole managerRole = sysRoleRepository.findByCode(ROLE_MANAGER_CODE)
                .orElseThrow(() ->
                        new BusinessException(
                                MessageCode.MANAGER_ROLE_NOT_CONFIGURED));

        // 7. Build user request
        UserCreateRequest userReq = UserCreateRequest.builder()
                .username(request.getUsername())
                .name(request.getName())
                .email(request.getEmail())
                .phone(request.getPhone())
                .password(request.getPassword())
                .branchId(request.getBranchId())
                .build();

        // 8. Assign role based on position
        if (isBranchManager) {
            userReq.setRoleIds(List.of(managerRole.getId()));
            userReq.setTypeAccount(RoleEnum.MANAGER.name());
        } else {
            userReq.setRoleIds(List.of(staffRole.getId()));
            userReq.setTypeAccount(RoleEnum.STAFF.name());
        }

        // 9. Create system user
        UserInfoResponse createdUser =
                sysUserService.createUser(userReq);

        // 10. Create employee profile
        Employee employee =
                employeeMapper.toEntity(request, createdUser.getId());

        employee.setEmployeeCode(generatedCode);

        Employee saved =
                employeeRepository.save(employee);

        // 11. Nếu là BRANCH_MANAGER → assign manager cho branch
        if (isBranchManager) {
            branch.setManagerId(createdUser.getId());
            branchRepository.save(branch);
        }

        // 12. Return response
        return enrichEmployeeResponse(saved);
    }


    /**
     * Generates a unique employee code in the format NVxxx (e.g. NV001, NV042).
     * Keeps incrementing the suffix until a free slot is found.
     */
    private String generateUniqueEmployeeCode() {
        long count = employeeRepository.count();
        int seq = (int) (count + 1);
        String code;
        do {
            code = String.format("NV%03d", seq);
            seq++;
        } while (employeeRepository.existsByEmployeeCode(code));
        return code;
    }


    @Override
    public PageResponse<EmployeeResponse> getEmployeesByBranch(UUID branchId, int page, int size) {
        branchRepository.findById(branchId)
                .orElseThrow(() -> new BusinessException(MessageCode.BRANCH_NOT_FOUND));

        EmployeeSearchDTO searchDTO = new EmployeeSearchDTO();
        searchDTO.setBranchId(branchId);
        searchDTO.setPage(page);
        searchDTO.setSize(size);

        Pageable pageable = PageRequest.of(page, size);
        Page<Employee> employeePage = employeeRepository.searchWithFilters(searchDTO, pageable);
        return PageResponse.of(toEnrichedPage(employeePage));
    }

    @Override
    public EmployeeResponse getEmployeeInfo(UUID userId) {
        Employee employee = employeeRepository.findByUserId(userId)
                .orElseThrow(() -> new BusinessException(MessageCode.EMPLOYEE_NOT_FOUND));

        return enrichEmployeeResponse(employee);
    }

    private EmployeeResponse enrichEmployeeResponse(Employee employee) {
        EmployeeResponse response = employeeMapper.toResponse(employee);
        
        // Fetch user info
        sysUserRepository.findById(employee.getUserId()).ifPresent(user -> {
            response.setUsername(user.getUsername());
            response.setName(user.getName());
            response.setEmail(user.getEmail());
            response.setPhone(user.getPhone());
        });
        
        // Fetch position name
        if (employee.getPositionId() != null) {
            positionRepository.findById(employee.getPositionId())
                    .ifPresent(position -> response.setPositionName(position.getName()));
        }
        
        // Fetch branch name
        if (employee.getBranchId() != null) {
            branchRepository.findById(employee.getBranchId())
                    .ifPresent(branch -> response.setBranchName(branch.getName()));
        }
        
        return response;
    }

    @Override
    @Transactional
    public EmployeeResponse updateEmployee(UUID userId, EmployeeUpdateRequest request) {
        Employee employee = employeeRepository.findByUserId(userId)
                .orElseThrow(() -> new BusinessException(MessageCode.EMPLOYEE_NOT_FOUND));

        if (request.getSalary() != null) {
            employee.setSalary(request.getSalary());
        }
        if (request.getHireDate() != null) {
            employee.setHireDate(request.getHireDate());
        }

        // Cập nhật branchId trước (nếu có) để dùng cho validation phía dưới
        if (request.getBranchId() == null) {
            // Nếu branchId trong request là null → reset branchId về null
            employee.setBranchId(null);
            Branch branch = branchRepository.findByManagerId(userId).orElse(null);
            if (branch != null) {
                // Nếu nhân viên đang là manager của chi nhánh cũ → xóa managerId ở chi nhánh cũ
                branch.setManagerId(null);
                branchRepository.save(branch);
            }
        } else {
            branchRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new BusinessException(MessageCode.BRANCH_NOT_FOUND));
            employee.setBranchId(request.getBranchId());
        }

        if (request.getPositionId() != null) {
            Position newPosition = positionRepository.findById(request.getPositionId())
                    .orElseThrow(() -> new BusinessException(MessageCode.POSITION_NOT_FOUND));

            boolean isChangingToBranchManager = PositionEnum.BRANCH_MANAGER.name().equals(newPosition.getCode());

            if (isChangingToBranchManager) {
                // BRANCH_MANAGER bắt buộc phải có branchId (từ request hoặc đã có sẵn)
                if (employee.getBranchId() == null) {
                    throw new BusinessException(MessageCode.BRANCH_REQUIRED_FOR_MANAGER);
                }
                setBranchManager(employee.getBranchId(), userId);
            } else {
                // Nếu đổi từ BRANCH_MANAGER sang role khác → xóa managerId ở branch cũ và reset branchId
                if (employee.getPositionId() != null) {
                    positionRepository.findById(employee.getPositionId()).ifPresent(oldPosition -> {
                        if (PositionEnum.BRANCH_MANAGER.name().equals(oldPosition.getCode())) {
                            if (employee.getBranchId() != null) {
                                branchRepository.findById(employee.getBranchId()).ifPresent(branch -> {
                                    if (userId.equals(branch.getManagerId())) {
                                        branch.setManagerId(null);
                                        branchRepository.save(branch);
                                    }
                                });
                            }
                            // Không phải BRANCH_MANAGER nữa → reset branchId về null
                            employee.setBranchId(null);
                        }
                    });
                }
            }
            employee.setPositionId(request.getPositionId());
        }

        Employee updated = employeeRepository.save(employee);
        return enrichEmployeeResponse(updated);
    }

    @Override
    @Transactional
    public EmployeeResponse transferEmployee(UUID userId, UUID branchId) {
        Employee employee = employeeRepository.findByUserId(userId)
                .orElseThrow(() -> new BusinessException(MessageCode.EMPLOYEE_NOT_FOUND));

        Branch newBranch = branchRepository.findById(branchId)
                .orElseThrow(() -> new BusinessException(MessageCode.BRANCH_NOT_FOUND));

        UUID oldBranchId = employee.getBranchId();

        // 1. Nếu nhân viên đang là quản lý của chi nhánh cũ → xóa managerId ở chi nhánh cũ
        if (oldBranchId != null && !oldBranchId.equals(branchId)) {
            branchRepository.findById(oldBranchId).ifPresent(oldBranch -> {
                if (userId.equals(oldBranch.getManagerId())) {
                    log.info("[Transfer] Clearing manager from old branch {}", oldBranchId);
                    oldBranch.setManagerId(null);
                    branchRepository.save(oldBranch);
                }
            });
        }

        // 2. Cập nhật chi nhánh của nhân viên
        employee.setBranchId(branchId);
        Employee updated = employeeRepository.save(employee);

        // 3. Nếu nhân viên là BRANCH_MANAGER → gán làm quản lý chi nhánh mới
        if (employee.getPositionId() != null) {
            positionRepository.findById(employee.getPositionId()).ifPresent(position -> {
                if (PositionEnum.BRANCH_MANAGER.name().equals(position.getCode())) {
                    log.info("[Transfer] Setting employee {} as manager of new branch {}", userId, branchId);
                    newBranch.setManagerId(userId);
                    branchRepository.save(newBranch);
                }
            });
        }

        return enrichEmployeeResponse(updated);
    }

    @Override
    @Transactional
    public void setBranchManager(UUID branchId, UUID managerId) {
        Branch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new BusinessException(MessageCode.BRANCH_NOT_FOUND));

        Employee newManager = employeeRepository.findByUserId(managerId)
                .orElseThrow(() -> new BusinessException(MessageCode.EMPLOYEE_NOT_FOUND));

        // Validate employee thuộc đúng chi nhánh
        if (!branchId.equals(newManager.getBranchId())) {
            throw new BusinessException(MessageCode.CANNOT_TRANSFER_MANAGER);
        }

        // Validate: người này đã là manager của chi nhánh khác chưa
        branchRepository.findByManagerId(managerId).ifPresent(existingBranch -> {
            if (!existingBranch.getId().equals(branchId)) {
                throw new BusinessException(MessageCode.MANAGER_ALREADY_EXISTS);
            }
        });
        // Hạ role manager cũ xuống STAFF
        if (branch.getManagerId() != null && !branch.getManagerId().equals(managerId)) {
            SysRole staffRole = sysRoleRepository.findByCode(ROLE_STAFF_CODE)
                    .orElseThrow(() -> new BusinessException(MessageCode.STAFF_ROLE_NOT_CONFIGURED));
            SysRole managerRole = sysRoleRepository.findByCode(ROLE_MANAGER_CODE)
                    .orElseThrow(() -> new BusinessException(MessageCode.MANAGER_ROLE_NOT_CONFIGURED));
            sysUserRoleRepository.findByUserId(branch.getManagerId()).stream()
                    .filter(ur -> ur.getRoleId().equals(managerRole.getId()))
                    .forEach(ur -> {
                        ur.setRoleId(staffRole.getId());
                        sysUserRoleRepository.save(ur);
                    });
        }

        // Nâng role nhân viên mới lên MANAGER
        SysRole managerRole = sysRoleRepository.findByCode(ROLE_MANAGER_CODE)
                .orElseThrow(() -> new BusinessException(MessageCode.MANAGER_ROLE_NOT_CONFIGURED));
        SysRole staffRole = sysRoleRepository.findByCode(ROLE_STAFF_CODE)
                .orElseThrow(() -> new BusinessException(MessageCode.STAFF_ROLE_NOT_CONFIGURED));
        sysUserRoleRepository.findByUserId(managerId).stream()
                .filter(ur -> ur.getRoleId().equals(staffRole.getId()))
                .forEach(ur -> {
                    ur.setRoleId(managerRole.getId());
                    sysUserRoleRepository.save(ur);
                });

        branch.setManagerId(managerId);
        branchRepository.save(branch);
    }

    /**
     * Search Employee with pagination and filter.
     *
     * @param searchDTO The search criteria and pagination information.
     * @return
     */
    @Override
    public PageResponse<EmployeeResponse> searchEmployees(EmployeeSearchDTO searchDTO) {
        Pageable pageable = PageRequest.of(searchDTO.getPage() - 1, searchDTO.getSize());
        Page<Employee> entityPage = employeeRepository.searchWithFilters(searchDTO, pageable);
        return PageResponse.of(toEnrichedPage(entityPage));
    }

    @Override
    @Transactional
    public void deactivateEmployee(UUID userId) {
        Employee employee = employeeRepository.findByUserId(userId)
                .orElseThrow(() -> new BusinessException(MessageCode.EMPLOYEE_NOT_FOUND));

        employeeRepository.softDeleteById(employee.getId());

        branchRepository.findByManagerId(userId).ifPresent(branch -> {
            branch.setManagerId(null);
            branchRepository.save(branch);
        });

        SysUser user = sysUserRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(MessageCode.USER_NOT_FOUND));
        user.setIsDelete(true);
        sysUserRepository.save(user);
    }

    private Page<EmployeeResponse> toEnrichedPage(Page<Employee> entityPage) {
        List<Employee> employees = entityPage.getContent();
        if (employees.isEmpty()) return entityPage.map(e -> employeeMapper.toResponse(e));

        Set<UUID> userIds = employees.stream().map(Employee::getUserId).collect(Collectors.toSet());
        Set<UUID> branchIds = employees.stream().map(Employee::getBranchId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<UUID> positionIds = employees.stream().map(Employee::getPositionId).filter(Objects::nonNull).collect(Collectors.toSet());

        Map<UUID, SysUser> userMap = sysUserRepository.findAllById(userIds)
                .stream().collect(Collectors.toMap(SysUser::getId, u -> u));
        Map<UUID, String> branchMap = branchRepository.findAllById(branchIds)
                .stream().collect(Collectors.toMap(Branch::getId, Branch::getName));
        Map<UUID, String> positionMap = positionRepository.findAllById(positionIds)
                .stream().collect(Collectors.toMap(Position::getId, Position::getName));

        // Build userId -> roleName map
        List<SysUserRole> userRoles = userIds.stream()
                .flatMap(uid -> sysUserRoleRepository.findByUserId(uid).stream())
                .collect(Collectors.toList());
        Set<UUID> allRoleIds = userRoles.stream().map(SysUserRole::getRoleId).collect(Collectors.toSet());
        Map<UUID, String> roleNameMap = sysRoleRepository.findAllById(allRoleIds)
                .stream().collect(Collectors.toMap(SysRole::getId, SysRole::getName));
        Map<UUID, String> userRoleMap = new java.util.HashMap<>();
        userRoles.forEach(ur -> userRoleMap.putIfAbsent(ur.getUserId(), roleNameMap.get(ur.getRoleId())));

        List<EmployeeResponse> responses = employees.stream().map(employee -> {
            EmployeeResponse response = employeeMapper.toResponse(employee);
            SysUser user = userMap.get(employee.getUserId());
            if (user != null) {
                response.setUsername(user.getUsername());
                response.setName(user.getName());
                response.setEmail(user.getEmail());
                response.setPhone(user.getPhone());
                response.setHireDate(user.getCreateTime() != null
                        ? user.getCreateTime().atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                        : null);
            }
            response.setBranchName(branchMap.get(employee.getBranchId()));
            response.setPositionName(positionMap.get(employee.getPositionId()));
            response.setRole(userRoleMap.get(employee.getUserId()));
            return response;
        }).collect(Collectors.toList());

        return new org.springframework.data.domain.PageImpl<>(responses, entityPage.getPageable(), entityPage.getTotalElements());
    }





}
