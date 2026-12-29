package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 管理端问诊详情视图：会话 + 消息 + 最近一次导诊
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultDetailVO implements Serializable {

    private ConsultSessionVO session;

    private List<ConsultationMessageVO> messages;

    private TriageRecordVO triage;

}
