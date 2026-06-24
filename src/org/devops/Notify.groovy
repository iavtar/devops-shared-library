package org.devops

/**
 * Notification helpers (Slack + email).
 *
 * Usage inside a vars/*.groovy post block:
 *   def notify = new org.devops.Notify(this)
 *   notify.slack('#builds', 'slack-token-cred-id')
 *   notify.email('team@example.com')
 */
class Notify implements Serializable {

    private static final long serialVersionUID = 1L
    def steps

    Notify(steps) {
        this.steps = steps
    }

    /**
     * Send a Slack message.
     * Requires the Slack Notification plugin and a configured credential.
     *
     * @param channel      e.g. '#builds'
     * @param credentialId Jenkins credential ID for the Slack token
     * @param color        'good' | 'warning' | 'danger' | hex color
     */
    void slack(String channel, String credentialId = 'slack-token', String color = '') {
        def status    = steps.currentBuild.currentResult ?: 'UNKNOWN'
        def resolvedColor = color ?: colorFor(status)
        def message   = buildMessage()

        steps.slackSend(
            channel: channel,
            color: resolvedColor,
            message: message,
            tokenCredentialId: credentialId
        )
    }

    /**
     * Send an email notification.
     * Uses the Email Extension plugin (email-ext).
     *
     * @param to  comma-separated recipient list
     */
    void email(String to) {
        def status  = steps.currentBuild.currentResult ?: 'UNKNOWN'
        def subject = "[Jenkins] ${status}: ${steps.env.JOB_NAME} #${steps.env.BUILD_NUMBER}"

        steps.emailext(
            to: to,
            subject: subject,
            body: """
                <h3>${subject}</h3>
                <p><b>Status:</b> ${status}</p>
                <p><b>Duration:</b> ${steps.currentBuild.durationString}</p>
                <p><b>Build URL:</b> <a href="${steps.env.BUILD_URL}">${steps.env.BUILD_URL}</a></p>
            """,
            mimeType: 'text/html'
        )
    }

    private String buildMessage() {
        def status = steps.currentBuild.currentResult ?: 'UNKNOWN'
        return "${status}: ${steps.env.JOB_NAME} #${steps.env.BUILD_NUMBER} " +
               "(<${steps.env.BUILD_URL}|Open>)"
    }

    private static String colorFor(String status) {
        switch (status) {
            case 'SUCCESS':  return 'good'
            case 'UNSTABLE': return 'warning'
            default:         return 'danger'
        }
    }
}
