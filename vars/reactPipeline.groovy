/**
 * React / Node.js CI/CD pipeline.
 *
 * Config options (all optional):
 *   nodeVersion         - NodeJS tool name configured in Jenkins (default: 'nodejs20')
 *   installCmd          - install command (default: 'npm ci')
 *   lintCmd             - lint command; skipped if empty (default: 'npm run lint')
 *   testCmd             - test command; skipped if empty (default: 'npm test -- --watchAll=false --passWithNoTests')
 *   buildCmd            - build command (default: 'npm run build')
 *   buildDir            - output directory to archive (default: 'build')
 *   dockerBuild         - build a Docker image from the built assets (default: false)
 *   dockerImage         - full image name, e.g. 'myorg/my-frontend' (required if dockerBuild)
 *   dockerCredentialsId - Jenkins credential ID for the container registry (default: 'dockerhub-creds')
 *   dockerRegistry      - registry prefix (default: '' = Docker Hub)
 *   envFile             - Jenkins secret-file credential ID to inject as .env (optional)
 *
 * Minimal Jenkinsfile usage:
 *   @Library('devops-shared-library') _
 *   reactPipeline()
 *
 * Full example:
 *   @Library('devops-shared-library') _
 *   reactPipeline(
 *       dockerBuild: true,
 *       dockerImage: 'myorg/my-react-app',
 *       dockerCredentialsId: 'dockerhub-creds',
 *       envFile: 'react-env-staging'
 *   )
 */
def call(Map config = [:]) {
    def nodeVersion  = config.get('nodeVersion', 'nodejs20')
    def installCmd   = config.get('installCmd', 'npm ci')
    def lintCmd      = config.get('lintCmd', 'npm run lint')
    def testCmd      = config.get('testCmd', 'npm test -- --watchAll=false --passWithNoTests')
    def buildCmd     = config.get('buildCmd', 'npm run build')
    def buildDir     = config.get('buildDir', 'build')
    def dockerBuild  = config.get('dockerBuild', false)
    def dockerImage  = config.get('dockerImage', '')
    def dockerCreds  = config.get('dockerCredentialsId', 'dockerhub-creds')
    def dockerReg    = config.get('dockerRegistry', '')
    def envFileId    = config.get('envFile', '')

    def imageTag     = env.BUILD_NUMBER ?: 'latest'
    def fullImage    = dockerReg ? "${dockerReg}/${dockerImage}" : dockerImage

    pipeline {
        agent any

        options {
            timestamps()
            ansiColor('xterm')
            timeout(time: 30, unit: 'MINUTES')
            buildDiscarder(logRotator(numToKeepStr: '10'))
        }

        tools {
            nodejs nodeVersion
        }

        stages {

            stage('Checkout') {
                steps { checkout scm }
            }

            stage('Inject .env') {
                when { expression { envFileId } }
                steps {
                    withCredentials([file(credentialsId: envFileId, variable: 'ENV_FILE')]) {
                        sh 'cp $ENV_FILE .env'
                    }
                }
            }

            stage('Install') {
                steps { sh installCmd }
            }

            stage('Lint') {
                when { expression { lintCmd } }
                steps { sh lintCmd }
            }

            stage('Test') {
                when { expression { testCmd } }
                steps { sh testCmd }
                post {
                    always {
                        junit(
                            testResults: '**/junit.xml,**/test-results/*.xml',
                            allowEmptyResults: true
                        )
                    }
                }
            }

            stage('Build') {
                steps {
                    sh buildCmd
                    archiveArtifacts(
                        artifacts: "${buildDir}/**/*",
                        allowEmptyArchive: true
                    )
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
                sh 'rm -f .env'
                cleanWs()
            }
            success { echo "[reactPipeline] SUCCESS — build #${env.BUILD_NUMBER}" }
            failure { echo "[reactPipeline] FAILED  — check test/lint output above" }
        }
    }
}
