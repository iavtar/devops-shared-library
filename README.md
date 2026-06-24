# DevOps Shared Library for Jenkins

A Jenkins Shared Library providing ready-made CI/CD pipelines for Terraform, Java/Maven, and React/Node.js projects. Add this library to Jenkins once — then any project Jenkinsfile can call a single function to get a full pipeline.

## Library Structure

```
jenkinsLibrary/
├── vars/
│   ├── buildPipeline.groovy       ← universal router (recommended entry point)
│   ├── terraformPipeline.groovy   ← Terraform init → plan → apply/destroy
│   ├── javaPipeline.groovy        ← Maven build → test → Docker push
│   └── reactPipeline.groovy       ← npm install → lint → test → build → Docker push
└── src/org/devops/
    ├── Docker.groovy              ← reusable Docker build/push helpers
    └── Notify.groovy             ← Slack & email notification helpers
```

---

## Step 1 — Register the Library in Jenkins

1. **Manage Jenkins → System → Global Pipeline Libraries**
2. Click **Add**
3. Fill in:
   - **Name:** `devops-shared-library`
   - **Default version:** `main` (or your default branch)
   - **Retrieval method:** Modern SCM → Git
   - **Project Repository:** URL of this repo
4. Save

---

## Step 2 — Use It in Any Project Jenkinsfile

### Universal router (simplest)

```groovy
@Library('devops-shared-library') _

buildPipeline(type: 'terraform')   // or 'java' / 'react'
```

The `type` field routes to the right pipeline automatically.

---

## Pipeline Reference

### `terraformPipeline` — Terraform Infrastructure

Stages: **Checkout → Init → Select Workspace → Validate → Plan → Approval → Apply / Destroy**

```groovy
@Library('devops-shared-library') _

terraformPipeline(
    dir: 'infra/aws',            // path to Terraform root module (default: '.')
    workspace: 'staging',         // Terraform workspace (default: 'default')
    awsCredentialsId: 'aws-creds',// Jenkins AWS credential ID
    varFile: 'envs/staging.tfvars',
    autoApply: false,             // true = skip the approval input gate
    destroy: false                // true = run destroy instead of apply
)
```

| Option | Default | Description |
|---|---|---|
| `dir` | `.` | Path to the Terraform root module |
| `workspace` | `default` | Terraform workspace |
| `awsCredentialsId` | `aws-credentials` | AWS key pair credential |
| `gcpCredentialsId` | — | GCP service account JSON credential |
| `varFile` | — | `-var-file` path |
| `backendConfig` | — | `-backend-config` argument |
| `autoApply` | `false` | Skip manual approval gate |
| `destroy` | `false` | Run `terraform destroy` |

---

### `javaPipeline` — Java / Maven

Stages: **Checkout → Build & Test → SonarQube (optional) → Docker Build & Push (optional)**

```groovy
@Library('devops-shared-library') _

javaPipeline(
    mavenGoals: 'clean verify',
    javaVersion: 'jdk21',         // tool name in Jenkins Global Tool Configuration
    mavenVersion: 'maven3',
    dockerBuild: true,
    dockerImage: 'myorg/my-spring-app',
    dockerCredentialsId: 'dockerhub-creds',
    sonarScan: true,
    sonarCredentialsId: 'sonar-token'
)
```

| Option | Default | Description |
|---|---|---|
| `mavenGoals` | `clean verify` | Maven lifecycle goals |
| `javaVersion` | `jdk21` | JDK tool name in Jenkins |
| `mavenVersion` | `maven3` | Maven tool name in Jenkins |
| `skipTests` | `false` | Pass `-DskipTests` |
| `dockerBuild` | `false` | Enable Docker image build & push |
| `dockerImage` | — | Image name, e.g. `myorg/myapp` |
| `dockerCredentialsId` | `dockerhub-creds` | Registry credential |
| `dockerRegistry` | — | Registry prefix (blank = Docker Hub) |
| `sonarScan` | `false` | Run `mvn sonar:sonar` |
| `sonarCredentialsId` | `sonar-token` | SonarQube token credential |

---

### `reactPipeline` — React / Node.js

Stages: **Checkout → Inject .env (optional) → Install → Lint → Test → Build → Docker Build & Push (optional)**

```groovy
@Library('devops-shared-library') _

reactPipeline(
    nodeVersion: 'nodejs20',      // tool name in Jenkins Global Tool Configuration
    dockerBuild: true,
    dockerImage: 'myorg/my-react-app',
    dockerCredentialsId: 'dockerhub-creds',
    envFile: 'react-env-staging'  // Jenkins secret-file credential ID
)
```

| Option | Default | Description |
|---|---|---|
| `nodeVersion` | `nodejs20` | NodeJS tool name in Jenkins |
| `installCmd` | `npm ci` | Install command |
| `lintCmd` | `npm run lint` | Lint command (set to `''` to skip) |
| `testCmd` | `npm test -- --watchAll=false --passWithNoTests` | Test command |
| `buildCmd` | `npm run build` | Build command |
| `buildDir` | `build` | Output folder to archive |
| `dockerBuild` | `false` | Enable Docker image build & push |
| `dockerImage` | — | Image name, e.g. `myorg/frontend` |
| `dockerCredentialsId` | `dockerhub-creds` | Registry credential |
| `dockerRegistry` | — | Registry prefix (blank = Docker Hub) |
| `envFile` | — | Secret-file credential ID copied to `.env` |

---

### `pythonPipeline` — Python

Stages: **Checkout → Setup venv → Format Check (optional) → Lint → Test → SonarQube (optional) → Docker Build & Push (optional)**

```groovy
@Library('devops-shared-library') _

pythonPipeline(
    requirementsFile: 'requirements/dev.txt',
    formatCheck: true,             // runs: black --check .
    coverageReport: true,          // generates coverage.xml for Sonar
    dockerBuild: true,
    dockerImage: 'myorg/my-python-api',
    dockerCredentialsId: 'dockerhub-creds',
    sonarScan: true
)
```

| Option | Default | Description |
|---|---|---|
| `pythonVersion` | `python3` | Python binary on the agent |
| `requirementsFile` | `requirements.txt` | pip requirements file path |
| `useVenv` | `true` | Isolate deps in a virtualenv |
| `lintCmd` | `flake8 .` | Lint command (set to `''` to skip) |
| `formatCheck` | `false` | Run `black --check .` |
| `testCmd` | `pytest --tb=short -q` | Test command |
| `coverageReport` | `false` | Generate `coverage.xml` (needed for Sonar) |
| `dockerBuild` | `false` | Enable Docker image build & push |
| `dockerImage` | — | Image name, e.g. `myorg/myapp` |
| `dockerCredentialsId` | `dockerhub-creds` | Registry credential |
| `dockerRegistry` | — | Registry prefix (blank = Docker Hub) |
| `sonarScan` | `false` | Run SonarQube analysis |
| `sonarCredentialsId` | `sonar-token` | SonarQube token credential |
| `sonarProjectKey` | `env.JOB_NAME` | SonarQube project key |

---

## Jenkins Tool Configuration Required

Before pipelines can pick up the right tool versions, configure these in  
**Manage Jenkins → Global Tool Configuration**:

| Plugin | Tool Name to Set | Used by |
|---|---|---|
| JDK | `jdk21` | `javaPipeline` |
| Maven | `maven3` | `javaPipeline` |
| NodeJS | `nodejs20` | `reactPipeline` |

---

## Jenkins Credentials Required

| Credential ID | Type | Used by |
|---|---|---|
| `aws-credentials` | AWS credentials | `terraformPipeline` |
| `dockerhub-creds` | Username/Password | `javaPipeline`, `reactPipeline` |
| `sonar-token` | Secret text | `javaPipeline` (optional) |
| `slack-token` | Secret text | `Notify.groovy` (optional) |

---

## Example Project Jenkinsfiles

### Terraform project
```groovy
@Library('devops-shared-library') _
terraformPipeline(dir: 'infra/', workspace: env.BRANCH_NAME == 'main' ? 'prod' : 'staging')
```

### Spring Boot API
```groovy
@Library('devops-shared-library') _
javaPipeline(dockerBuild: true, dockerImage: 'myorg/api', sonarScan: true)
```

### React frontend
```groovy
@Library('devops-shared-library') _
reactPipeline(dockerBuild: true, dockerImage: 'myorg/frontend', envFile: 'react-env-prod')
```

### Python API / service
```groovy
@Library('devops-shared-library') _
pythonPipeline(dockerBuild: true, dockerImage: 'myorg/python-api', formatCheck: true, coverageReport: true)
```

### Via universal router
```groovy
@Library('devops-shared-library') _
buildPipeline(type: 'react', dockerBuild: true, dockerImage: 'myorg/frontend')

@Library('devops-shared-library') _
buildPipeline(type: 'python', dockerBuild: true, dockerImage: 'myorg/python-api')
```
