/**
 * Java / Maven CI/CD pipeline.
 *
 * Config options (all optional):
 *   mavenGoals          - Maven goals to run (default: 'clean verify')
 *   mavenOpts           - extra MAVEN_OPTS (default: '-Xmx1g')
 *   javaVersion         - JDK tool name configured in Jenkins (default: 'jdk21')
 *   mavenVersion        - Maven tool name configured in Jenkins (default: 'maven3')
 *   dockerBuild         - build a Docker image after the Maven build (default: false)
 *   dockerImage         - full image name, e.g. 'myorg/myapp' (required if dockerBuild)
 *   dockerCredentialsId - Jenkins credential ID for the container registry (default: 'dockerhub-creds')
 *   dockerRegistry      - registry prefix (default: '' = Docker Hub)
 *   skipTests           - pass -DskipTests (default: false)
 *   sonarScan           - run SonarQube analysis stage (default: false)
 *   sonarCredentialsId  - Jenkins credential ID for SonarQube token (default: 'sonar-token')
 *
 * Minimal Jenkinsfile usage:
 *   @Library('devops-shared-library') _
 *   javaPipeline()
 *
 * Full example:
 *   @Library('devops-shared-library') _
 *   javaPipeline(
 *       dockerBuild: true,
 *       dockerImage: 'myorg/my-spring-app',
 *       dockerCredentialsId: 'dockerhub-creds',
 *       sonarScan: true
 *   )
 */
def call(Map config = [:]) {
    def mavenGoals     = config.get('mavenGoals', 'clean verify')
    def mavenOpts      = config.get('mavenOpts', '-Xmx1g')
    def javaVersion    = config.get('javaVersion', 'jdk21')
    def mavenVersion   = config.get('mavenVersion', 'maven3')
    def dockerBuild    = config.get('dockerBuild', false)
    def dockerImage    = config.get('dockerImage', '')
    def dockerCreds    = config.get('dockerCredentialsId', 'dockerhub-creds')
    def dockerRegistry = config.get('dockerRegistry', '')
    def skipTests      = config.get('skipTests', false)
    def sonarScan      = config.get('sonarScan', false)
    def sonarCreds     = config.get('sonarCredentialsId', 'sonar-token')

    def imageTag       = env.BUILD_NUMBER ?: 'latest'
    def fullImage      = dockerRegistry ? "${dockerRegistry}/${dockerImage}" : dockerImage
    def mvnFlags       = skipTests ? '-DskipTests' : ''

    pipeline {
        agent any

        options {
            timestamps()
            ansiColor('xterm')
            timeout(time: 45, unit: 'MINUTES')
            buildDiscarder(logRotator(numToKeepStr: '10'))
        }

        tools {
            jdk   javaVersion
            maven mavenVersion
        }

        environment {
            MAVEN_OPTS = mavenOpts
        }

        stages {

            stage('Checkout') {
                steps { checkout scm }
            }

            stage('Build & Test') {
                steps {
                    sh "mvn ${mavenGoals} ${mvnFlags}"
                }
                post {
                    always {
                        junit(
                            testResults: '**/target/surefire-reports/*.xml',
                            allowEmptyResults: true
                        )
                        archiveArtifacts(
                            artifacts: '**/target/*.jar,**/target/*.war',
                            allowEmptyArchive: true
                        )
                    }
                }
            }

            stage('SonarQube Analysis') {
                when { expression { sonarScan } }
                steps {
                    withCredentials([string(credentialsId: sonarCreds, variable: 'SONAR_TOKEN')]) {
                        sh "mvn sonar:sonar -Dsonar.login=${SONAR_TOKEN}"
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
                                echo \$DOCKER_PASS | docker login ${dockerRegistry} -u \$DOCKER_USER --password-stdin
                                docker push ${fullImage}:${imageTag}
                                docker push ${fullImage}:latest
                            """
                        }
                    }
                }
            }
        }

        post {
            always { cleanWs() }
            success { echo "[javaPipeline] SUCCESS — build #${env.BUILD_NUMBER}" }
            failure { echo "[javaPipeline] FAILED  — check test reports above" }
        }
    }
}
