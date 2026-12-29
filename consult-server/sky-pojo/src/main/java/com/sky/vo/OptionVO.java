package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 下拉选项视图（医生 / 科室）
 * <p>
 * 只携带下拉框与列表回显需要的字段：id、名称、所属科室。
 * 与 {@link DoctorVO}（含简介、擅长、头像、状态）和 Department 实体（含简介、排序）区分开——
 * 排班号源 / HIS 停诊 / 工作台这类**医生也能用**的页面只需要下拉，
 * 不该因为要拉下拉数据就去调管理员专属的 /admin/doctor、/admin/department（那会 403）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OptionVO implements Serializable {

    /** 主键 */
    private Long id;

    /** 名称（医生姓名 / 科室名） */
    private String name;

    /** 医生所属科室 id（科室选项为 null） */
    private Long departmentId;

    /** 医生所属科室名（科室选项为 null） */
    private String departmentName;

}
