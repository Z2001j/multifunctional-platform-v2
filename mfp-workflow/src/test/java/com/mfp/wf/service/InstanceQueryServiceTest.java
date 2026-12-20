package com.mfp.wf.service;

import com.mfp.api.feign.OrgClient;
import com.mfp.wf.engine.FieldPermissionEvaluator.UserRelation;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.entity.ProcessAttachment;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.entity.WfFile;
import com.mfp.wf.mapper.FormDataMapper;
import com.mfp.wf.mapper.FormDefinitionMapper;
import com.mfp.wf.mapper.InstanceLogMapper;
import com.mfp.wf.mapper.ProcessAttachmentMapper;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.mapper.ProcessInstanceMapper;
import com.mfp.wf.mapper.SurveyTargetMapper;
import com.mfp.wf.mapper.TaskMapper;
import com.mfp.wf.mapper.WfFileMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 实例详情装配单测（FR-WF-12）：附件列表同样受字段级权限约束。
 * 纯 Mockito，不起 Spring 容器。
 */
class InstanceQueryServiceTest {

    private InstanceQueryService service;
    private WorkflowEngine engine;
    private ProcessInstanceMapper instanceMapper;
    private FormDefinitionMapper formMapper;
    private ProcessDefinitionMapper definitionMapper;
    private ProcessAttachmentMapper attachmentMapper;
    private WfFileMapper fileMapper;

    @BeforeEach
    void setUp() {
        instanceMapper = mock(ProcessInstanceMapper.class);
        TaskMapper taskMapper = mock(TaskMapper.class);
        InstanceLogMapper logMapper = mock(InstanceLogMapper.class);
        FormDataMapper formDataMapper = mock(FormDataMapper.class);
        definitionMapper = mock(ProcessDefinitionMapper.class);
        SurveyTargetMapper surveyTargetMapper = mock(SurveyTargetMapper.class);
        formMapper = mock(FormDefinitionMapper.class);
        engine = mock(WorkflowEngine.class);
        attachmentMapper = mock(ProcessAttachmentMapper.class);
        fileMapper = mock(WfFileMapper.class);
        OrgClient orgClient = mock(OrgClient.class);
        service = new InstanceQueryService(instanceMapper, taskMapper, logMapper, formDataMapper,
                definitionMapper, surveyTargetMapper, formMapper, engine, attachmentMapper, fileMapper, orgClient);
    }

    @Test
    void instanceDetail_hidesAttachmentsOfFieldsInvisibleToViewer() {
        ProcessInstance instance = new ProcessInstance();
        instance.setId("PI1");
        instance.setDefinitionId(1L);
        instance.setInitiatorId("u1");
        instance.setStatus("RUNNING");
        instance.setCurrentNode("approve");
        ProcessDefinition def = new ProcessDefinition();
        def.setId(1L);
        def.setProcKey("p1");
        def.setName("测试流程");
        def.setVersion(1);
        def.setBizType("MANUAL");
        ProcessModel.NodeDef approve = new ProcessModel.NodeDef();
        approve.setKey("approve");
        approve.setType("APPROVAL");
        approve.setName("主管审批");
        ProcessModel.NodeDef start = new ProcessModel.NodeDef();
        start.setKey("start");
        start.setType("START");
        ProcessModel model = new ProcessModel();
        model.setNodes(List.of(start, approve));
        model.setFlows(List.of());
        when(instanceMapper.selectById("PI1")).thenReturn(instance);
        when(definitionMapper.selectById(1L)).thenReturn(def);
        when(engine.parseModel(def)).thenReturn(model);
        when(engine.currentData(instance)).thenReturn(Map.of("files", List.of(1L)));
        when(engine.formIdOf(instance, def)).thenReturn(10L);
        FormDefinition form = new FormDefinition();
        form.setId(10L);
        form.setSchemaJson("{\"fields\":[{\"key\":\"files\",\"label\":\"附件\",\"type\":\"ATTACHMENT\"},"
                + "{\"key\":\"secret\",\"label\":\"机密附件\",\"type\":\"ATTACHMENT\"}]}");
        when(formMapper.selectById(10L)).thenReturn(form);
        when(engine.relationOf(eq(instance), eq("u2"))).thenReturn(new UserRelation(false, true, false, List.of()));
        when(engine.viewData(eq(instance), any(), any(), eq("u2"))).thenReturn(Map.of("files", List.of(1L)));
        when(attachmentMapper.selectList(any())).thenReturn(List.of(
                attachment(1L, "approve", "files"), attachment(2L, "approve", "secret")));
        when(fileMapper.selectList(any())).thenReturn(List.of(file(1L, "a.pdf"), file(2L, "b.pdf")));
        when(engine.canViewAttachment("PI1", "approve", "files", "u2")).thenReturn(true);
        when(engine.canViewAttachment("PI1", "approve", "secret", "u2")).thenReturn(false);

        Map<String, Object> detail = service.instanceDetail("PI1", "u2");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> attachments = (List<Map<String, Object>>) detail.get("attachments");
        assertEquals(1, attachments.size(), "无权字段的附件不应出现在详情里");
        assertEquals("a.pdf", attachments.get(0).get("fileName"));
    }

    private static ProcessAttachment attachment(long fileId, String nodeKey, String fieldKey) {
        ProcessAttachment a = new ProcessAttachment();
        a.setInstanceId("PI1");
        a.setNodeKey(nodeKey);
        a.setFieldKey(fieldKey);
        a.setFileId(fileId);
        return a;
    }

    private static WfFile file(long id, String name) {
        WfFile f = new WfFile();
        f.setId(id);
        f.setFileName(name);
        f.setStatus("MERGED");
        return f;
    }
}
