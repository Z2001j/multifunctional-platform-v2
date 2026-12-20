package com.mfp.wf.service;

import com.mfp.wf.engine.FieldPermissionEvaluator.UserRelation;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.entity.FormData;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.entity.SurveyTarget;
import com.mfp.wf.entity.Task;
import com.mfp.wf.kafka.WfEventPublisher;
import com.mfp.wf.mapper.FormDataMapper;
import com.mfp.wf.mapper.FormDefinitionMapper;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.mapper.ProcessInstanceMapper;
import com.mfp.wf.mapper.SurveyTargetMapper;
import com.mfp.wf.mapper.TaskMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 问卷单测（FR-WF-05）：提交的表单数据必须挂到任务上，统计才能取到答案；
 * 每份问卷一个内部定义，版本号必须递增（proc_key + version 有唯一键，固定写 1 会让第二份问卷 500）。
 * 纯 Mockito，不起 Spring 容器。
 */
class SurveyServiceTest {

    private SurveyService service;
    private ProcessDefinitionMapper definitionMapper;
    private FormDefinitionMapper formMapper;
    private WorkflowEngine engine;
    private TaskMapper taskMapper;
    private SurveyTargetMapper surveyTargetMapper;
    private FormDataMapper formDataMapper;
    private ProcessInstanceMapper instanceMapper;

    private ProcessInstance instance;

    @BeforeEach
    void setUp() {
        definitionMapper = mock(ProcessDefinitionMapper.class);
        formMapper = mock(FormDefinitionMapper.class);
        instanceMapper = mock(ProcessInstanceMapper.class);
        taskMapper = mock(TaskMapper.class);
        surveyTargetMapper = mock(SurveyTargetMapper.class);
        formDataMapper = mock(FormDataMapper.class);
        engine = mock(WorkflowEngine.class);
        service = new SurveyService(definitionMapper, formMapper, instanceMapper, taskMapper,
                surveyTargetMapper, formDataMapper, engine, mock(WfEventPublisher.class));

        instance = new ProcessInstance();
        instance.setId("PI1");
        instance.setDefinitionId(1L);
        instance.setTitle("满意度问卷");
        instance.setStatus("RUNNING");
        ProcessDefinition def = new ProcessDefinition();
        def.setId(1L);
        def.setSurveyConfig("{\"anonymous\":false}");
        FormDefinition form = new FormDefinition();
        form.setId(10L);
        form.setSchemaJson("{\"fields\":[{\"key\":\"satisfaction\",\"label\":\"满意度\",\"type\":\"RADIO\","
                + "\"required\":true,\"options\":[\"满意\",\"一般\",\"不满意\"]},"
                + "{\"key\":\"channels\",\"label\":\"了解渠道\",\"type\":\"CHECKBOX\",\"options\":[\"同事\",\"邮件\",\"公告\"]}]}");
        when(instanceMapper.selectById("PI1")).thenReturn(instance);
        when(definitionMapper.selectById(1L)).thenReturn(def);
        ProcessModel model = new ProcessModel();
        ProcessModel.NodeDef start = new ProcessModel.NodeDef();
        start.setKey("start");
        start.setType("START");
        model.setNodes(List.of(start));
        model.setFlows(List.of());
        when(engine.parseModel(def)).thenReturn(model);
        when(engine.formIdOf(instance, def)).thenReturn(10L);
        when(formMapper.selectById(10L)).thenReturn(form);
        when(engine.relationOf(eq(instance), any())).thenReturn(new UserRelation(false, false, false, List.of()));
    }

    @Test
    void submitSurvey_linksFormDataToTask() {
        Task task = new Task();
        task.setId("TK1");
        task.setInstanceId("PI1");
        task.setNodeKey("start");
        task.setAssigneeId("u1");
        task.setStatus("PENDING");
        when(taskMapper.selectById("TK1")).thenReturn(task);
        FormData fd = new FormData();
        fd.setId(77L);
        when(engine.createFormData(eq(10L), eq("PI1"), eq("TK1"), any(), eq("u1"))).thenReturn(fd);
        when(surveyTargetMapper.selectOne(any())).thenReturn(new SurveyTarget());
        when(surveyTargetMapper.selectCount(any())).thenReturn(0L);

        service.submitSurvey("TK1", Map.of("satisfaction", "满意"), "u1");

        ArgumentCaptor<Task> saved = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).updateById(saved.capture());
        assertEquals("AGREED", saved.getValue().getStatus());
        // 表单数据必须回挂到任务：统计按 task.formData_id 取答案
        assertEquals(77L, saved.getValue().getFormDataId());
    }

    @Test
    void send_firstSurvey_internalDefinitionVersionIs1() {
        stubPublishedForm();
        when(engine.newId("PI")).thenReturn("PI9");
        when(engine.newId("TK")).thenReturn("TK9");
        when(definitionMapper.selectOne(any())).thenReturn(null);

        service.send(10L, "第一份问卷", List.of("u1"), null, false, "admin");

        assertEquals(1, insertedSurveyDefinition().getVersion());
        assertEquals("SURVEY_INTERNAL", insertedSurveyDefinition().getProcKey());
    }

    @Test
    void send_secondSurvey_internalDefinitionVersionIncrements() {
        stubPublishedForm();
        ProcessDefinition existing = new ProcessDefinition();
        existing.setProcKey("SURVEY_INTERNAL");
        existing.setVersion(1);
        when(definitionMapper.selectOne(any())).thenReturn(existing);
        when(engine.newId("PI")).thenReturn("PI9");
        when(engine.newId("TK")).thenReturn("TK9");

        service.send(10L, "第二份问卷", List.of("u1"), null, true, "admin");

        // 第二份问卷必须拿到新的版本号，否则撞 (proc_key, version) 唯一键
        assertEquals(2, insertedSurveyDefinition().getVersion());
    }

    private void stubPublishedForm() {
        FormDefinition form = new FormDefinition();
        form.setId(10L);
        form.setStatus("PUBLISHED");
        when(formMapper.selectById(10L)).thenReturn(form);
    }

    private ProcessDefinition insertedSurveyDefinition() {
        ArgumentCaptor<ProcessDefinition> saved = ArgumentCaptor.forClass(ProcessDefinition.class);
        verify(definitionMapper).insert(saved.capture());
        return saved.getValue();
    }

    @Test
    void statistics_countsChoicesFromSubmittedAnswers() {
        Task task = new Task();
        task.setId("TK1");
        task.setAssigneeId("u1");
        task.setStatus("AGREED");
        task.setFormDataId(77L);
        when(taskMapper.selectList(any())).thenReturn(List.of(task));
        FormData fd = new FormData();
        fd.setId(77L);
        fd.setData("{\"satisfaction\":\"满意\",\"channels\":[\"邮件\",\"公告\"],\"comment\":\"挺好\"}");
        when(formDataMapper.selectById(77L)).thenReturn(fd);
        SurveyTarget target = new SurveyTarget();
        target.setStatus("SUBMITTED");
        when(surveyTargetMapper.selectList(any())).thenReturn(List.of(target));

        Map<String, Object> stats = service.statistics("PI1");

        assertEquals(1L, stats.get("submitted"));
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Long>> choiceStats = (Map<String, Map<String, Long>>) stats.get("choiceStats");
        assertEquals(1L, choiceStats.get("satisfaction").get("满意"));
        assertEquals(1L, choiceStats.get("channels").get("邮件"));
        assertEquals(1L, choiceStats.get("channels").get("公告"));
    }

    @Test
    void statistics_returnsFieldLabelsForDisplay() {
        instance.setFormId(10L);
        FormDefinition form = new FormDefinition();
        form.setId(10L);
        form.setSchemaJson("{\"fields\":[{\"key\":\"satisfaction\",\"label\":\"满意度\",\"type\":\"RADIO\"},"
                + "{\"key\":\"channels\",\"label\":\"了解渠道\",\"type\":\"CHECKBOX\"}]}");
        when(formMapper.selectById(10L)).thenReturn(form);

        @SuppressWarnings("unchecked")
        Map<String, String> labels = (Map<String, String>) service.statistics("PI1").get("fieldLabels");

        assertEquals("满意度", labels.get("satisfaction"));
        assertEquals("了解渠道", labels.get("channels"));
    }

    @Test
    void statistics_noFormBound_returnsEmptyLabels() {
        @SuppressWarnings("unchecked")
        Map<String, String> labels = (Map<String, String>) service.statistics("PI1").get("fieldLabels");

        assertTrue(labels.isEmpty());
    }
}
