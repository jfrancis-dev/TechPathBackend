// Used by request.test.js: the real config pointed at a local fake server, with one clear and one mixed profile.
import config from '../promptfooconfig.js';

const [provider] = config.providers;
export default {
  ...config,
  providers: [{ ...provider, config: { ...provider.config, apiBaseUrl: process.env.STUB_URL, apiKey: 'fake-key' } }],
  tests: [config.tests[0], config.tests[12]],
};
