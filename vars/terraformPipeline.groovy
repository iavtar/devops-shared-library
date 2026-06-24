/**
 * Terraform CI/CD pipeline.
 *
 * Config options (all optional):
 *   dir                 - path to Terraform root module (default: '.')
 *   workspace           - Terraform workspace to use (default: 'default')
 *   autoApply           - skip manual approval gate (default: false)
 *   destroy             - run destroy instead of apply (default: false)
 *   awsCredentialsId    - Jenkins credential ID for AWS keys (default: 'aws-credentials')
 *   gcpCredentialsId    - Jenkins credential ID for GCP service account JSON (optional)
 *   varFile             - path to .tfvars file to pass with -var-file (optional)
 *   backendConfig       - extra -backend-config args as a string (optional)
 *
 * Minimal Jenkinsfile usage:
 *   @Library('devops-shared-library') _
 *   terraformPipeline()
 *
 * Full example:
 *   @Library('devops-shared-library') _
 *   terraformPipeline(
 *       dir: 'infra/aws',
 *       workspace: 'staging',
 *       awsCredentialsId: 'aws-staging-creds',
 *       varFile: 'envs/staging.tfvars',
 *       autoApply: false
 *   )
 */
def call(Map config = [:]) {
    def tfDir         = config.get('dir', '.')
    def tfWorkspace   = config.get('workspace', 'default')
    def autoApply     = config.get('autoApply', false)
    def destroy       = config.get('destroy', false)
    def awsCreds      = config.get('awsCredentialsId', 'aws-credentials')
    def gcpCreds      = config.get('gcpCredentialsId', '')
    def varFile       = config.get('varFile', '')
    def backendConfig = config.get('backendConfig', '')

    def varFileArg    = varFile ? "-var-file=${varFile}" : ''
    def backendArgs   = backendConfig ? "-backend-config=${backendConfig}" : ''

    pipeline {
        agent any

        options {
            timestamps()
            ansiColor('xterm')
            timeout(time: 60, unit: 'MINUTES')
            buildDiscarder(logRotator(numToKeepStr: '10'))
        }

        environment {
            TF_IN_AUTOMATION = 'true'
            TF_CLI_ARGS      = '-no-color'
        }

        stages {

            stage('Checkout') {
                steps { checkout scm }
            }

            stage('Terraform Init') {
                steps {
                    script {
                        def initCmd = "terraform -chdir=${tfDir} init -reconfigure ${backendArgs}"
                        if (awsCreds) {
                            withCredentials([[
                                $class: 'AmazonWebServicesCredentialsBinding',
                                credentialsId: awsCreds,
                                accessKeyVariable: 'AWS_ACCESS_KEY_ID',
                                secretKeyVariable: 'AWS_SECRET_ACCESS_KEY'
                            ]]) {
                                sh initCmd
                            }
                        } else if (gcpCreds) {
                            withCredentials([file(credentialsId: gcpCreds, variable: 'GOOGLE_APPLICATION_CREDENTIALS')]) {
                                sh initCmd
                            }
                        } else {
                            sh initCmd
                        }
                    }
                }
            }

            stage('Select Workspace') {
                steps {
                    sh """
                        terraform -chdir=${tfDir} workspace select ${tfWorkspace} \
                            || terraform -chdir=${tfDir} workspace new ${tfWorkspace}
                    """
                }
            }

            stage('Validate') {
                steps { sh "terraform -chdir=${tfDir} validate" }
            }

            stage('Plan') {
                steps {
                    sh "terraform -chdir=${tfDir} plan ${varFileArg} -out=tfplan"
                    sh "terraform -chdir=${tfDir} show -no-color tfplan > tfplan.txt"
                    archiveArtifacts artifacts: 'tfplan.txt', allowEmptyArchive: true
                }
            }

            stage('Approval') {
                when { expression { !autoApply && !destroy } }
                steps {
                    input(
                        message: "Apply Terraform plan in workspace '${tfWorkspace}'?",
                        ok: 'Apply',
                        submitterParameter: 'APPROVER'
                    )
                }
            }

            stage('Apply') {
                when { expression { !destroy } }
                steps { sh "terraform -chdir=${tfDir} apply -auto-approve tfplan" }
            }

            stage('Destroy') {
                when { expression { destroy } }
                steps {
                    input(
                        message: "DANGER: Permanently destroy '${tfWorkspace}' infrastructure?",
                        ok: 'Yes, Destroy'
                    )
                    sh "terraform -chdir=${tfDir} destroy ${varFileArg} -auto-approve"
                }
            }
        }

        post {
            always {
                sh "rm -f ${tfDir}/tfplan tfplan.txt"
                cleanWs()
            }
            success { echo "[terraformPipeline] SUCCESS — workspace: ${tfWorkspace}" }
            failure { echo "[terraformPipeline] FAILED  — check the plan output above" }
        }
    }
}
