package com.example.CineBook.dto.sysPermission;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SysPermissionResponse implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private UUID id;
    private String permission;
    private String code;
    private String description;
}
