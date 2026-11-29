package com.mfp.org.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.org.entity.Position;
import com.mfp.org.mapper.PositionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PositionService {

    private final PositionMapper positionMapper;

    public List<Position> all() {
        return positionMapper.selectList(new LambdaQueryWrapper<Position>()
                .eq(Position::getStatus, "ENABLED").orderByAsc(Position::getId));
    }

    public Position byId(Long id) {
        return id == null ? null : positionMapper.selectById(id);
    }

    public Position create(Position p) {
        p.setId(null);
        if (p.getStatus() == null) p.setStatus("ENABLED");
        positionMapper.insert(p);
        return p;
    }

    public Position update(Position p) {
        Position old = positionMapper.selectById(p.getId());
        if (old == null) throw new BizException(ErrorCode.NOT_FOUND, "岗位不存在");
        old.setName(p.getName());
        old.setCode(p.getCode());
        old.setStatus(p.getStatus());
        old.setRemark(p.getRemark());
        positionMapper.updateById(old);
        return old;
    }
}
