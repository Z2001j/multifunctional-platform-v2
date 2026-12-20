package com.mfp.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.org.entity.Position;
import com.mfp.org.service.PositionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 岗位管理（FR-SYS-07）
 */
@RestController
@RequestMapping("/api/web/org/positions")
@RequiredArgsConstructor
public class PositionController {

    private final PositionService positionService;

    @GetMapping
    public R<List<Position>> all() {
        return R.ok(positionService.all());
    }

    @PostMapping
    @SaCheckPermission("org:position:manage")
    @Audit(module = "组织管理", action = "新增岗位", key = "p.name")
    public R<Position> create(@RequestBody Position p) {
        return R.ok(positionService.create(p));
    }

    @PutMapping("/{id}")
    @SaCheckPermission("org:position:manage")
    @Audit(module = "组织管理", action = "修改岗位", key = "id")
    public R<Position> update(@PathVariable Long id, @RequestBody Position p) {
        p.setId(id);
        return R.ok(positionService.update(p));
    }
}
