package com.nebula.scribe.service;

import com.nebula.scribe.dto.LoreRelationSaveRequest;
import com.nebula.scribe.vo.LoreRelationVO;

import java.util.List;

/**
 * 人物与设定关系边服务接口
 * 1. 查询作品下所有有效的人物与设定关系边
 * 2. 新建与逻辑删除作品下的有向关系边，并校验端点设定归属
 *
 * @date: 2026-12-26 17:19:00
 * @author xiangqian
 */
public interface ScribeRelationService {

    /**
     * 获取作品下的全部关系边列表
     *
     * @param workId 作品ID
     * @return 关系边视图列表
     */
    List<LoreRelationVO> list(Long workId);

    /**
     * 新建一条人物或设定关系边
     *
     * @param workId 作品ID
     * @param req    关系边保存请求体
     * @return 创建成功的关系边视图对象
     */
    LoreRelationVO create(Long workId, LoreRelationSaveRequest req);

    /**
     * 逻辑删除一条关系边
     *
     * @param workId     作品ID
     * @param relationId 关系边ID
     */
    void delete(Long workId, Long relationId);
}
