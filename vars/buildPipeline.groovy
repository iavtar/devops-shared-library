/**
 * Universal pipeline router.
 *
 * Usage in a project Jenkinsfile:
 *
 *   @Library('devops-shared-library') _
 *   buildPipeline(type: 'terraform', dir: 'infra/', workspace: 'staging')
 *
 * Supported types: terraform | java | maven | react | node | nodejs | python
 */
def call(Map config = [:]) {
    def type = config.get('type', '').toLowerCase().trim()

    if (!type) {
        error "[buildPipeline] 'type' is required. Supported values: terraform, java, react, python"
    }

    switch (type) {
        case 'terraform':
            terraformPipeline(config)
            break
        case ['java', 'maven']:
            javaPipeline(config)
            break
        case ['react', 'node', 'nodejs']:
            reactPipeline(config)
            break
        case 'python':
            pythonPipeline(config)
            break
        default:
            error "[buildPipeline] Unknown type '${type}'. Supported: terraform, java, react, python"
    }
}
