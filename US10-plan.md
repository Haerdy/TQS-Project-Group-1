# Plano Detalhado de Implementação e Testes — US-10 (Jira: TG-17)

## 1. Visão Geral da User Story e Regras de Negócio

- **User Story:** `US10 — Reassign orders on failure or by hand` ([docs/User Stories .docx](file:///home/mmarques/hdd/2026_27/TQS/TQS-Project-Group-1/docs/User%20Stories%20.docx))
- **Jira Issue Key:** `TG-17` (branch atual: `feat/TG-17-reassign-failed-orders`)
- **Épico:** 4 — Dispatch & assignment | **Persona:** System Admin | **Prioridade:** Must
- **Descrição:** Como *System Admin*, quero que as encomendas sejam reatribuídas automaticamente quando o seu robô falha antes da recolha, e poder reatribuir ou reprioritizar encomendas manualmente, para que uma avaria ou emergência não deixe medicação por entregar.

### Critérios de Aceitação (Cenários US-10)

| # | Cenário | Tags | Comportamento Esperado |
|---|---------|------|------------------------|
| 1 | *A robot fails before pickup* | `@US10 @BR12` | Encomenda `ASSIGNED` volta à fila (`CREATED`) mantendo `isUrgent` e `createdAt` originais, e é atribuída ao próximo robô elegível. |
| 2 | *A robot fails after pickup* | `@US10 @BR12` | Encomenda `IN_TRANSIT` passa a `FAILED` com motivo `"Robot malfunction during delivery"`; é gerado um alerta `"Robot failure"` (`AlertType.ROBOT_FAILURE`) para o robô. |
| 3 | *Reassign an order by hand* | `@US10` | Encomenda `ASSIGNED` passa para o novo robô elegível; robô anterior fica disponível (`IDLE`); é registado log de override com utilizador, data/hora e nota. |
| 4 | *Manual reassignment still respects the business rules* | `@US10 @BR1` | Reatribuição manual para robô com bateria `< 20%` (ex.: `15%`) é recusada com `"<robotName> is below the minimum battery level"`. (Aplicar também BR2, BR3, BR4). |
| 5 | *An order in transit cannot be reassigned* | `@US10` | Tentar reatribuir encomenda `IN_TRANSIT` é recusado com `"The medicines are already on board"`. |
| 6 | *Reprioritize a waiting order* | `@US10 @BR11` | Alterar uma encomenda em espera (`CREATED`) de `Normal` para `Urgent` coloca-a à frente das encomendas `Normal` (mesmo mais antigas) na próxima atribuição. |

### Regras de Negócio Aplicáveis ([TäheLaev — Business Rules table.docx](file:///home/mmarques/hdd/2026_27/TQS/TQS-Project-Group-1/docs/T%C3%A4heLaev%20%E2%80%94%20Business%20Rules%20table.docx))

- **BR1:** Robô disponível (`ACTIVE` + `IDLE`) e bateria `>= 20%` (`19%` recusado, `20%` aceite).
- **BR2:** Bateria após viagem de ida e volta estimada `>= 10%` (dreno `5%/km`: a `30%`, `4.0 km` aceite -> `10%`; `4.2 km` recusado -> `9%`).
- **BR3:** Peso da encomenda `> 0` e `<= robot.maxWeight`.
- **BR4:** Encomenda com `needsRefrigeration == true` só pode ser atribuída a robô `Refrigerated`.
- **BR10:** Isolamento de tenant/hospital (`404` para registos de outro hospital) e controlo de papel (`403` para papel não autorizado).
- **BR11:** Encomendas em espera são atribuídas por prioridade (`isUrgent = true` primeiro) e depois por `createdAt` mais antigo.
- **BR12:** Em caso de falha/recall do robô: encomenda `ASSIGNED` volta à fila preservando prioridade e `createdAt` originais; encomenda `IN_TRANSIT` passa a `FAILED`.

---

## 2. Estado Atual do Código e Lacunas Identificadas

### O que já existe no Backend
- **Serviços (stubs com `UnsupportedOperationException`):**
  - `DispatchService`: `dispatchOrder(Parcel)`, `processWaitingOrders(UUID fleetId)`, `handleRobotMalfunction(UUID robotId, String reason)`, `recallRobot(UUID robotId, String reason)`, `manualReassign(Long parcelId, UUID newRobotId, String note)`.
  - `AlertService`: `createAlert(UUID fleetId, UUID robotId, AlertType type, String message, float value)`.
  - `ParcelService` e `RobotService`.
- **Domínio e Enums:**
  - `Parcel` (`status`, `isUrgent`, `createdAt`, `weight`, `needsRefrigeration`, `robot`, `fleet`, `deliveryCost` com `distanceKm`).
  - `Robot` (`Standard`, `Refrigerated`), `RobotStatus` (`IDLE`, `EN_ROUTE`, `PAUSED`, `CHARGING`, `OFFLINE`), `RobotLifecycle` (`REGISTERED`, `ACTIVE`, `OUT_OF_SERVICE`, `RETIRED`).
  - `Alert` e `AlertType` (`ROBOT_FAILURE`, `NO_ROBOTS_AVAILABLE`, etc.).
- **Repositórios:**
  - `ParcelRepository` já inclui `findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(UUID fleetId, ParcelStatus status)` (pronto para BR11).
  - `RobotRepository` já inclui `findByFleetIdAndLifecycleAndStatus(...)` e `findByIdAndFleetId(...)`.
- **Infraestrutura Xray / Testes:**
  - `pom.xml` inclui `app.getxray:xray-junit-extensions:0.8.0` e JaCoCo (`minimum 0.80`, atualmente com `haltOnFailure=false`).
  - `src/test/resources/META-INF/services/org.junit.platform.launcher.TestExecutionListener` ativa `EnhancedLegacyXmlReportGeneratingListener`.
  - `XraySmokeTest.java` demonstra a anotação `@Requirement("TG-21")` nos métodos `@Test`.
  - `.github/workflows/ci.yml` executa `./mvnw -B clean verify` com PostgreSQL 16 e importa `target/surefire-reports/*.xml` para o projeto `TG` no Xray Cloud.

### Lacunas a Resolver para a US-10
1. **`Parcel` sem campo de motivo de falha:** falta `failureReason` em `Parcel.java`, `ParcelDto.java` e `docker/init.sql` (para `"Robot malfunction during delivery"`).
2. **Sem auditoria de reatribuições manuais:** falta entidade/tabela para guardar `user` (`SystemAdmin`), `timestamp`, `note`, `parcel`, `previousRobot` e `newRobot` (Cenário 3).
3. **Assinatura incompleta de `DispatchService.manualReassign`:** atualmente é `manualReassign(Long parcelId, UUID newRobotId, String note)`, sem identificador do utilizador que executa o override nem validação de tenant (BR10).
4. **Sem método/endpoint de reprioritização:** não existe método em `ParcelService`/`DispatchService` nem endpoint em `ParcelController` para alterar `isUrgent` numa encomenda `CREATED` (Cenário 6).
5. **Sem endpoints REST para reatribuição e avaria:** `ParcelController` / `RobotController` não expõem endpoints para `reassign`, `priority` ou `malfunction`.
6. **Sem `@RestControllerAdvice` nem exceções de negócio:** não há mapeamento uniforme para respostas `400`, `403`, `404`, `409` com as mensagens exigidas.
7. **Dependência com US-09 e Autenticação:** `dispatchOrder` e `processWaitingOrders` (US-09) também estão por implementar, e ainda não existe camada de autenticação/Spring Security no projeto.
8. **Relação `@OneToOne` entre `Parcel` e `Robot`:** em `Parcel.java` (`@OneToOne private Robot robot`) e `Robot.java` (`@OneToOne private Parcel currentParcel`). Quando uma encomenda passa a `FAILED`, `robot.currentParcel` tem de ficar `null`; em `Parcel`, se o robô voltar a ser usado noutra encomenda, convém confirmar se `parcel.robot` mantém referência histórica (compatível com SQL `init.sql`, mas `@ManyToOne` em JPA evitaria conflito semântico de 1:1 no histórico).

---

## 3. Plano de Implementação

### Passo 1 — Alterações no Modelo de Domínio, Schema e DTOs

1. **Atualizar `Parcel.java` e `ParcelDto.java`:**
   - Adicionar `private String failureReason;` (`@Column(name = "failure_reason")`).
   - Atualizar `docker/init.sql` com `failure_reason VARCHAR(255)` na tabela `parcels`.
   - Rever mapeamento `Parcel.robot`: alterar `@OneToOne` para `@ManyToOne` (mantendo a coluna `robot_id`), permitindo que um robô tenha histórico de encomendas entregues/falhadas enquanto `Robot.currentParcel` representa apenas a encomenda ativa atual.
2. **Criar entidade de auditoria `DispatchOverrideLog.java` e `DispatchOverrideLogRepository.java`:**
   - Campos:
     - `id` (`UUID`, `@GeneratedValue(strategy = GenerationType.UUID)`)
     - `parcel` (`@ManyToOne`, `nullable = false`)
     - `previousRobot` (`@ManyToOne`, nullable caso a encomenda estivesse `CREATED`)
     - `newRobot` (`@ManyToOne`, `nullable = false`)
     - `performedBy` (`@ManyToOne SystemAdmin`, `nullable = false`)
     - `note` (`String`, `nullable = false`)
     - `createdAt` (`LocalDateTime`, `nullable = false`)
   - Adicionar tabela correspondente em `docker/init.sql`.
3. **Criar novos DTOs em `com.tahelaev.tahelaev.dto`:**
   - `ManualReassignRequestDto`: `UUID newRobotId` (`@NotNull`), `String note` (`@NotBlank`), `UUID systemAdminId` (enquanto não houver autenticação por token/sessão).
   - `ParcelPriorityUpdateDto`: `Boolean urgent` (`@NotNull`).
   - `RobotMalfunctionRequestDto`: `String reason` (opcional; default `"Robot malfunction during delivery"`).
   - `DispatchOverrideLogDto`: para devolver/consultar auditoria nos endpoints/testes.

### Passo 2 — Exceções de Domínio e Tratamento Global de Erros

1. Criar pacote `com.tahelaev.tahelaev.exception` com:
   - `ResourceNotFoundException` -> HTTP `404 Not Found` (ex.: encomenda/robô inexistente ou pertencente a outra `Fleet`, cumprindo BR10).
   - `BusinessRuleViolationException` -> HTTP `400 Bad Request` ou `422 Unprocessable Entity` / `409 Conflict` (ex.: bateria `< 20%`, peso excedido, não refrigerado, encomenda já `IN_TRANSIT`).
   - `ForbiddenOperationException` -> HTTP `403 Forbidden` (BR10, quando aplicável a papéis).
2. Criar `GlobalExceptionHandler` (`@RestControllerAdvice`) devolvendo payload estruturado (`status`, `message`, `timestamp`) com a mensagem exata de cada regra para validação direta nos testes de integração.

### Passo 3 — Implementação dos Serviços (`AlertService`, `DispatchService`, `ParcelService`, `RobotService`)

1. **`AlertService.createAlert(...)`:**
   - Carregar `Fleet` (e `Robot` opcional), construir `Alert` com `type`, `message`, `value`, `time = LocalDateTime.now()`, `acknowledged = false`, guardar via `AlertRepository`.
2. **Helper partilhado de elegibilidade em `DispatchService` (reutilizável por US-09 e US-10):**
   - Criar método privado/package-private `validateRobotEligibility(Robot robot, Parcel parcel)` (e versão booleana `isRobotEligible(Robot robot, Parcel parcel)` para seleção automática) aplicando uniformemente:
     - Mesmo hospital/frota (`robot.getFleet().getId().equals(parcel.getFleet().getId())`).
     - Estado operacional e ciclo de vida: `robot.getLifecycle() == RobotLifecycle.ACTIVE` e `robot.getStatus() == RobotStatus.IDLE`.
     - **BR1:** `robot.getBattery() >= 20.0f` -> mensagem: `"<robotName> is below the minimum battery level"`.
     - **BR2:** Bateria após ida e volta `>= 10.0f` (ex.: `battery - roundTripKm * 5.0f >= 10.0f`).
     - **BR3:** `parcel.getWeight() > 0 && parcel.getWeight() <= robot.getMaxWeight()`.
     - **BR4:** Se `parcel.isNeedsRefrigeration()`, `robot instanceof Refrigerated`.
3. **`DispatchService.handleRobotMalfunction(UUID robotId, String reason)` (`@Transactional`):**
   - Obter `Robot` (ou `ResourceNotFoundException`).
   - Definir `robot.setStatus(RobotStatus.OFFLINE)`.
   - Criar alerta via `alertService.createAlert(fleetId, robotId, AlertType.ROBOT_FAILURE, "Robot failure: " + robot.getName(), 0.0f)`.
   - Se `robot.getCurrentParcel() != null`:
     - Obter `Parcel parcel = robot.getCurrentParcel()`.
     - Libertar robô: `robot.setCurrentParcel(null)` e `robot.setCurWeight(0.0f)`.
     - **Se `parcel.getStatus() == ParcelStatus.ASSIGNED` (antes da recolha — Cenário 1 / BR12):**
       - `parcel.setRobot(null)`
       - `parcel.setStatus(ParcelStatus.CREATED)`
       - **Não alterar** `parcel.isUrgent()` nem `parcel.getCreatedAt()`.
       - Guardar `robot` e `parcel`.
       - Chamar `dispatchOrder(parcel)` para tentar atribuição imediata ao próximo robô elegível (ou deixar na fila / gerar alerta `NO_ROBOTS_AVAILABLE`).
     - **Se `parcel.getStatus() == ParcelStatus.IN_TRANSIT` (após recolha — Cenário 2 / BR12):**
       - `parcel.setStatus(ParcelStatus.FAILED)`
       - `parcel.setFailureReason("Robot malfunction during delivery")` (ou `reason` se personalizado quando não nulo/vazio, mantendo `"Robot malfunction during delivery"` como padrão para avaria).
       - Guardar `robot` e `parcel`.
4. **`DispatchService.manualReassign(Long parcelId, UUID newRobotId, String note, UUID systemAdminId)` (`@Transactional`):**
   - Manter sobrecarga ou atualizar assinatura no `DispatchService`.
   - Validar `SystemAdmin` e isolamento de tenant (BR10): `parcel` e `newRobot` devem pertencer à `fleet` do `SystemAdmin` (caso contrário `404`).
   - Validar estado da encomenda:
     - Se `parcel.getStatus() == ParcelStatus.IN_TRANSIT`: lançar `BusinessRuleViolationException("The medicines are already on board")` (**Cenário 5**).
     - Se `parcel.getStatus()` for terminal (`DELIVERED`, `CANCELLED`, `FAILED`, `RETURNED`): recusar reatribuição.
   - Validar `newRobot` contra `validateRobotEligibility(newRobot, parcel)` (**Cenário 4 / BR1–BR4**).
   - Se `parcel.getRobot() != null` (`previousRobot`):
     - `previousRobot.setCurrentParcel(null)`
     - `previousRobot.setCurWeight(0.0f)`
     - `previousRobot.setStatus(RobotStatus.IDLE)`
     - Guardar `previousRobot`.
   - Atribuir `newRobot`:
     - `newRobot.setCurrentParcel(parcel)`
     - `newRobot.setCurWeight(parcel.getWeight())`
     - `newRobot.setStatus(RobotStatus.EN_ROUTE)`
     - `parcel.setRobot(newRobot)`
     - `parcel.setStatus(ParcelStatus.ASSIGNED)`
   - Persistir `DispatchOverrideLog` com `parcel`, `previousRobot`, `newRobot`, `performedBy`, `note`, `createdAt = LocalDateTime.now()` (**Cenário 3**).
   - *(Nota: após libertar `previousRobot`, decidir se `processWaitingOrders` deve correr só se `previousRobot` ficar `IDLE` e elegível — atenção para não interferir com `newRobot` já atribuído.)*
5. **Reprioritização de Encomenda em Espera (`DispatchService.reprioritizeOrder(Long parcelId, boolean urgent, UUID systemAdminId)` ou em `ParcelService`):**
   - Validar `Parcel` e tenant (BR10).
   - Validar `parcel.getStatus() == ParcelStatus.CREATED` (só encomendas em espera podem ser reprioritizadas na fila).
   - Atualizar `parcel.setUrgent(urgent)` mantendo `createdAt` original.
   - Guardar `parcel` e invocar `processWaitingOrders(parcel.getFleet().getId())` (**Cenário 6 / BR11**).
6. **Implementação mínima de apoio (US-09 necessário para Cenários 1 e 6):**
   - `dispatchOrder(Parcel)` e `processWaitingOrders(UUID fleetId)`:
     - Consultar fila com `parcelRepository.findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(fleetId, ParcelStatus.CREATED)` (BR11).
     - Consultar robôs candidatos com `robotRepository.findByFleetIdAndLifecycleAndStatus(fleetId, RobotLifecycle.ACTIVE, RobotStatus.IDLE)`.
     - Selecionar o robô elegível (BR1–BR4) mais próximo do ponto de recolha (desempate por maior bateria).
     - Se encontrado, atribuir; se não encontrado, manter `CREATED` e emitir alerta `AlertType.NO_ROBOTS_AVAILABLE` (evitando duplicação de alertas se já houver um ativo, ou conforme US-09).
7. **Ligação com Telemetria (`RobotService.updateTelemetry`):**
   - Quando a telemetria reportar `RobotStatus.OFFLINE` para um robô com encomenda em curso, delegar em `dispatchService.handleRobotMalfunction(robotId, "Robot went offline")`.

### Passo 4 — Endpoints REST

1. **`ParcelController`:**
   - `POST /api/parcels/{id}/reassign` — recebe `ManualReassignRequestDto`, devolve `200 OK` com `ParcelDto`.
   - `PATCH /api/parcels/{id}/priority` — recebe `ParcelPriorityUpdateDto`, devolve `200 OK` com `ParcelDto`.
   - *(Opcional útil para UI/auditoria)* `GET /api/parcels/{id}/reassignments` — devolve lista de `DispatchOverrideLogDto`.
2. **`RobotController`:**
   - `POST /api/robots/{id}/malfunction` — recebe `RobotMalfunctionRequestDto` (opcional), chama `dispatchService.handleRobotMalfunction(id, reason)`, devolve `200 OK` com `RobotDto`.

---

## 4. Plano Detalhado de Testes (Associados ao Jira `TG-17`)

### Convenção Xray Obrigatória
Seguindo exatamente o padrão de [XraySmokeTest.java](file:///home/mmarques/hdd/2026_27/TQS/TQS-Project-Group-1/Backend/tahelaev/src/test/java/com/tahelaev/tahelaev/XraySmokeTest.java):
- Importar `app.getxray.xray.junit.customjunitxml.annotations.Requirement`.
- Anotar **cada método de teste** (`@Test` / `@ParameterizedTest`) com `@Requirement("TG-17")` para que o `EnhancedLegacyXmlReportGeneratingListener` gere os atributos Xray nos ficheiros `target/surefire-reports/*.xml` importados pelo pipeline CI.
- Garantir cobertura JaCoCo `>= 80%` nas classes criadas/alteradas (`DispatchService`, `ParcelController`, `RobotController`, `AlertService`, `GlobalExceptionHandler`).

```java
@Test
@Requirement("TG-17")
void shouldRequeueAssignedParcelWithOriginalPriorityWhenRobotMalfunctions() {
    // ...
}
```

### 4.1. Testes Unitários — `DispatchServiceUS10Test.java` (JUnit 5 + Mockito)
Todos os métodos anotados com `@Requirement("TG-17")`:

1. **Avaria antes da recolha (`@US10 @BR12` — Cenário 1):**
   - `handleRobotMalfunction_whenParcelAssigned_requeuesPreservingUrgencyAndCreatedAtAndReassignsNextRobot`:
     - Dado `O-100` (`isUrgent=true`, `createdAt=10:00`, `ASSIGNED` a `R-01`) e `R-02` elegível.
     - Quando `handleRobotMalfunction(R-01)` executa.
     - Verificar: `R-01` fica `OFFLINE` e `currentParcel=null`; alerta `ROBOT_FAILURE` criado; `O-100` mantém `isUrgent=true` e `createdAt=10:00`; `O-100` é reatribuída a `R-02` (`ASSIGNED`, `R-02` passa a `EN_ROUTE`).
   - `handleRobotMalfunction_whenParcelAssignedAndNoOtherRobotAvailable_keepsParcelQueued`:
     - Quando não há outro robô elegível, `O-100` permanece `CREATED` na fila com `isUrgent=true` e `createdAt=10:00`, `robot=null`, e é gerado alerta `NO_ROBOTS_AVAILABLE`.
2. **Avaria após a recolha (`@US10 @BR12` — Cenário 2):**
   - `handleRobotMalfunction_whenParcelInTransit_marksParcelFailedAndCreatesAlert`:
     - Dado `O-100` (`IN_TRANSIT` em `R-01`).
     - Quando `handleRobotMalfunction(R-01)` executa.
     - Verificar: `O-100.status == FAILED`, `O-100.failureReason == "Robot malfunction during delivery"`, `R-01.status == OFFLINE`, `R-01.currentParcel == null`, e `AlertService.createAlert(..., AlertType.ROBOT_FAILURE, ...)` invocado.
3. **Reatribuição manual com sucesso (`@US10` — Cenário 3):**
   - `manualReassign_whenAssignedAndNewRobotEligible_reassignsReleasesOldRobotAndLogsOverride`:
     - Dado `O-100` (`ASSIGNED` a `R-01`), `R-02` elegível, e `SystemAdmin` da mesma `Fleet`.
     - Quando `manualReassign(O-100, R-02, "R-01 blocked in corridor", adminId)`.
     - Verificar: `O-100.robot == R-02`, `R-02.status == EN_ROUTE`, `R-01.status == IDLE` e `R-01.currentParcel == null`, e `DispatchOverrideLogRepository.save(...)` chamado com `performedBy=admin`, `note="R-01 blocked in corridor"` e timestamp não nulo.
4. **Regras de negócio na reatribuição manual (`@US10 @BR1 @BR2 @BR3 @BR4` — Cenário 4 + fronteiras):**
   - `manualReassign_whenRobotBatteryBelowMinimum_throwsException` (`@ParameterizedTest` com `15.0f`, `19.0f`, `19.9f`):
     - Lança exceção com `"R-04 is below the minimum battery level"`; nenhuma alteração persistida.
   - `manualReassign_whenRobotBatteryAtExactMinimum_succeeds` (fronteira `20.0f` — BR1):
     - Reatribuição aceite com `20.0f` (quando distância cumpre BR2).
   - `manualReassign_whenBatteryInsufficientForRoundTrip_throwsException` (fronteira BR2: `30%` com `4.2 km` -> `9% < 10%` recusado; `4.0 km` -> `10%` aceite).
   - `manualReassign_whenParcelExceedsMaxWeight_throwsException` (fronteira BR3: `10.1 kg` em robô `10.0 kg` recusado; `10.0 kg` aceite).
   - `manualReassign_whenRefrigeratedParcelAssignedToStandardRobot_throwsException` (BR4).
   - `manualReassign_whenTargetRobotNotActiveOrNotIdle_throwsException` (ex.: `OUT_OF_SERVICE`, `CHARGING`, `EN_ROUTE`, `OFFLINE`).
5. **Recusa de reatribuição em trânsito (`@US10` — Cenário 5):**
   - `manualReassign_whenParcelInTransit_throwsMedicinesAlreadyOnBoard`:
     - Lança exceção com `"The medicines are already on board"`.
   - `manualReassign_whenParcelInTerminalState_throwsException` (`DELIVERED`, `CANCELLED`, `FAILED`).
6. **Reprioritização de encomenda em espera (`@US10 @BR11` — Cenário 6):**
   - `reprioritizeOrder_whenChangedToUrgent_isDispatchedBeforeOlderNormalOrder`:
     - Dadas `O-1` (`Normal`, `10:00`, `CREATED`) e `O-3` (`Normal`, `10:02`, `CREATED`).
     - Quando `O-3` passa a `Urgent` e um robô fica disponível.
     - Verificar que `O-3` é atribuída antes de `O-1`.
7. **Isolamento de tenant (`@US10 @BR10`):**
   - `manualReassign_whenParcelOrRobotFromAnotherFleet_throwsResourceNotFound`.
   - `reprioritizeOrder_whenParcelFromAnotherFleet_throwsResourceNotFound`.

### 4.2. Testes de Repositório — `ParcelAndOverrideRepositoryTest.java` (`@DataJpaTest`)
- Configurar H2 em `src/test/resources/application.properties` (ou perfil `test`) para executar `@DataJpaTest` sem exigir PostgreSQL externo nos testes rápidos de repositório, mantendo compatibilidade com PostgreSQL no CI.
- Testes com `@Requirement("TG-17")`:
  - `findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc_ordersUrgentFirstThenOldestCreatedAt`: verifica ordenação real em SQL/JPA com `O-1` (Normal, 10:00), `O-2` (Urgent, 10:05) e `O-3` (Normal, 10:02) -> ordem `O-2`, `O-1`, `O-3`; e após reprioritizar `O-3` para `Urgent` -> `O-3` precede `O-1`.
  - Persistência e leitura de `DispatchOverrideLog` e `Parcel.failureReason`.

### 4.3. Testes de Integração API — `DispatchIntegrationTest.java` (`@SpringBootTest` + `MockMvc`)
Todos anotados com `@Requirement("TG-17")`:
- `POST /api/robots/{id}/malfunction`:
  - Cenário 1: encomenda `ASSIGNED` é reatribuída automaticamente ao robô elegível e devolve estado atualizado; alerta `ROBOT_FAILURE` gravado na BD.
  - Cenário 2: encomenda `IN_TRANSIT` passa a `FAILED` com `failureReason = "Robot malfunction during delivery"` e alerta `ROBOT_FAILURE` gravado.
- `POST /api/parcels/{id}/reassign`:
  - Cenário 3: retorna `200 OK`, robô anterior fica `IDLE`, novo robô fica `EN_ROUTE`, log `DispatchOverrideLog` persistido.
  - Cenário 4: retorna `400`/`409` com `"R-04 is below the minimum battery level"`.
  - Cenário 5: retorna `400`/`409` com `"The medicines are already on board"`.
  - BR10: retorna `404` se `parcelId` ou `newRobotId` pertencer a outra `Fleet`.
- `PATCH /api/parcels/{id}/priority`:
  - Cenário 6: altera `isUrgent` para `true`, dispara despacho ou reordena fila, retorna `200 OK`.

---

## 5. Sequência Recomendada de Execução (Commits Atómicos `TG-17`)

Seguindo [git_and_jira_integration_policy.md](file:///home/mmarques/hdd/2026_27/TQS/TQS-Project-Group-1/docs/git_and_jira_integration_policy.md):
1. `TG-17 feat: add failure reason to parcel and dispatch override log entity`
2. `TG-17 feat: add domain exceptions and global exception handler`
3. `TG-17 feat: implement order dispatch, malfunction handling, manual reassign and reprioritization`
4. `TG-17 feat: expose REST endpoints for manual reassign, reprioritization and robot malfunction`
5. `TG-17 test: add unit, repository and integration tests for US10 linked to TG-17`
6. Validar `./mvnw -B clean verify` (garantir cobertura JaCoCo `>= 80%` e XMLs Xray gerados em `target/surefire-reports/`).
