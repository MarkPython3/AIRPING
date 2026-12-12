import { test } from 'node:test';
import assert from 'node:assert/strict';
import { androidDownloadUrl } from '../lib/download.ts';

test('Android distribution accepts HTTPS release links and rejects embedded credentials or unsafe schemes', () => {
  const prior = process.env.AIRPING_ANDROID_DOWNLOAD_URL;
  try {
    for (const value of ['', 'not a url', 'javascript:alert(1)', 'http://release.example/app.apk', 'https://token@release.example/app.apk']) {
      process.env.AIRPING_ANDROID_DOWNLOAD_URL = value;
      assert.equal(androidDownloadUrl(), null);
    }
    process.env.AIRPING_ANDROID_DOWNLOAD_URL='https://release.example/airping.apk';
    assert.equal(androidDownloadUrl(), 'https://release.example/airping.apk');
  } finally {
    if (prior===undefined) delete process.env.AIRPING_ANDROID_DOWNLOAD_URL;
    else process.env.AIRPING_ANDROID_DOWNLOAD_URL=prior;
  }
});
