using './main.bicep'

param owner = readEnvironmentVariable('TECHPATH_OWNER')
param apiLocation = readEnvironmentVariable('TECHPATH_API_REGION', 'southeastasia')
param staticLocation = readEnvironmentVariable('TECHPATH_SWA_REGION', 'eastasia')
param staticWebAppName = readEnvironmentVariable('TECHPATH_SWA_NAME', 'swa-techpath-prod')
param deployApi = readEnvironmentVariable('TECHPATH_DEPLOY_API', 'false') == 'true'
param image = readEnvironmentVariable('TECHPATH_IMAGE', '')
param dbUrl = readEnvironmentVariable('DB_URL', '')
param dbUsername = readEnvironmentVariable('DB_USERNAME', '')
param dbPassword = readEnvironmentVariable('DB_PASSWORD', '')
param dbCaCert = readEnvironmentVariable('DB_CA_CERT', '')
param jwtSecret = readEnvironmentVariable('JWT_SECRET', '')
param geminiApiKey = readEnvironmentVariable('GEMINI_API_KEY', '')
param geminiModel = readEnvironmentVariable('GEMINI_MODEL', 'gemini-3.5-flash-lite')
param groqApiKey = readEnvironmentVariable('GROQ_API_KEY', '')
param groqModel = readEnvironmentVariable('GROQ_MODEL', 'openai/gpt-oss-120b')
