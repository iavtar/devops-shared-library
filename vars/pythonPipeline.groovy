/**
 * Python CI/CD pipeline.
 *
 * Config options (all optional):
 *   pythonVersion       - python binary to use (default: 'python3')
 *   requirementsFile    - path to requirements file (default: 'requirements.txt')
 *   useVenv             - create an isolated virtualenv (default: true)
 *   lintCmd             - lint command; set to '' to skip (default: 'flake8 .')
 *   formatCheck         - run black --check to enforce formatting (default: false)
 *   testCmd             - test command (default: 'pytest --tb=short -q')
 *   coverageReport      - generate coverage XML for SonarQube etc. (default: false)
 *   dockerBuild         - build a Docker image after tests pass (default: false)
 *   dockerImage         - full image name, e.g. 'myorg/my-api' (required if dockerBuild)
 *   dockerCredentialsId - Jenkins credential ID for the container registry (default: 'dockerhub-creds')
 *   dockerRegistry      - registry prefix (default: '' = Docker Hub)
 *   sonarScan           - run SonarQube analysis (default: false)
 *   sonarCredentialsId  - Jenkins credential ID for SonarQube token (default: 'sonar-token')
 *   sonarProjectKey     - SonarQube project key (default: env.JOB_NAME)
 *
 * Minimal Jenkinsfile usage:
 *   @Library('devops-shared-library') _
 *   pythonPipeline()
 *
 * Full example:
 *   @Library('devops-shared-library') _
 *   pythonPipeline(
 *       requirementsFile: 'requirements/dev.txt',
 *       formatCheck: true,
 *       coverageReport: true,
 *       dockerBuild: true,
 *       dockerImage: 'myorg/my-python-api',
 *       dockerCredentialsId: 'dockerhub-creds',
 *       sonarScan: true
 *   )
 */
def call(Map config = [:]) {
    def pythonBin    = config.get('pythonVersion', 'python3')
    def reqFile      = config.get('requirementsFile', 'requirements.txt')
    def useVenv      = config.get('useVenv', true)
    def lintCmd      = config.get('lintCmd', 'flake8 .')
    def formatCheck  = config.get('formatCheck', false)
    def testCmd      = config.get('testCmd', 'pytest --tb=short -q')
    def coverage     = config.get('coverageReport', false)
    def dockerBuild  = config.get('dockerBuild', false)
    def dockerImage  = config.get('dockerImage', '')
    def dockerCreds  = config.get('dockerCredentialsId', 'dockerhub-creds')
    def dockerReg    = config.get('dockerRegistry', '')
    def sonarScan    = config.get('sonarScan', false)
    def sonarCreds   = config.get('sonarCredentialsId', 'sonar-token')
    def sonarKey     = config.get('sonarProjectKey', '')

    def imageTag     = env.BUILD_NUMBER ?: 'latest'
    def fullImage    = dockerReg ? "${dockerReg}/${dockerImage}" : dockerImage

    // Prefix all python/pip commands with the venv activation when useVenv is true
    def activate     = useVenv ? '. .venv/bin/activate && ' : ''
    def pip          = "${activate}pip"
    def python       = "${activate}${pythonBin}"

    pipeline {
        agent any

        options {
            timestamps()
            ansiColor('xterm')
            timeout(time: 30, unit: 'MINUTES')
            buildDiscarder(logRotator(numToKeepStr: '10'))
        }

        stages {

            stage('Checkout') {
                steps { checkout scm }
            }

            stage('Setup Environment') {
                steps {
                    script {
                        if (useVenv) {
                            sh "${pythonBin} -m venv .venv"
                            sh "${activate}pip install --upgrade pip"
                        }
                        sh "${pip} install -r ${reqFile}"

                        // Install lint/format tools if not in requirements
                        if (lintCmd.startsWith('flake8')) {
                            sh "${pip} install flake8 --quiet"
                        }
                        if (formatCheck) {
                            sh "${pip} install black --quiet"
                        }
                        if (coverage) {
                            sh "${pip} install pytest-cov --quiet"
                        }
                    }
                }
            }

            stage('Format Check') {
                when { expression { formatCheck } }
                steps { sh "${activate}black --check ." }
            }

            stage('Lint') {
                when { expression { lintCmd } }
                steps { sh "${activate}${lintCmd}" }
            }

            stage('Test') {
                steps {
                    script {
                        def coverageArgs = coverage ? '--cov=. --cov-report=xml --cov-report=term-missing' : ''
                        sh "${activate}${testCmd} ${coverageArgs}"
                    }
                }
                post {
                    always {
                        junit(
                            testResults: '**/junit.xml,**/test-results/*.xml',
                            allowEmptyResults: true
                        )
                        script {
                            if (coverage) {
                                archiveArtifacts artifacts: 'coverage.xml', allowEmptyArchive: true
                            }
                        }
                    }
                }
            }

            stage('SonarQube Analysis') {
                when { expression { sonarScan } }
                steps {
                    script {
                        def projectKey = sonarKey ?: env.JOB_NAME.replaceAll('[^a-zA-Z0-9_.-]', '_')
                        withCredentials([string(credentialsId: sonarCreds, variable: 'SONAR_TOKEN')]) {
                            sh """
                                ${activate}pip install sonar-scanner-python --quiet || true
                                sonar-scanner \
                                    -Dsonar.projectKey=${projectKey} \
                                    -Dsonar.sources=. \
                                    -Dsonar.python.coverage.reportPaths=coverage.xml \
                                    -Dsonar.login=\$SONAR_TOKEN
                            """
                        }
                    }
                }
            }

            stage('Docker Build & Push') {
                when { expression { dockerBuild && dockerImage } }
                steps {
                    script {
                        sh "docker build -t ${fullImage}:${imageTag} -t ${fullImage}:latest ."
                        withCredentials([usernamePassword(
                            credentialsId: dockerCreds,
                            usernameVariable: 'DOCKER_USER',
                            passwordVariable: 'DOCKER_PASS'
                        )]) {
                            sh """
                                echo \$DOCKER_PASS | docker login ${dockerReg} -u \$DOCKER_USER --password-stdin
                                docker push ${fullImage}:${imageTag}
                                docker push ${fullImage}:latest
                            """
                        }
                    }
                }
            }
        }

        post {
            always {
                sh 'rm -rf .venv'
                cleanWs()
            }
            success { echo "[pythonPipeline] SUCCESS — build #${env.BUILD_NUMBER}" }
            failure { echo "[pythonPipeline] FAILED  — check lint/test output above" }
        }
    }
}
