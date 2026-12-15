import { initializeApp } from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-app.js';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut,
  onAuthStateChanged
} from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js';
import {
  getFirestore,
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  onSnapshot,
  serverTimestamp
} from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js';

const FIREBASE_CONFIG = {
  apiKey: 'AIzaSyBkjS_Q7hNbFuICuV6dIaX-S5eMzv-IUSU',
  authDomain: 'gen-lang-client-0963903017.firebaseapp.com',
  projectId: 'gen-lang-client-0963903017',
  storageBucket: 'gen-lang-client-0963903017.firebasestorage.app',
  messagingSenderId: '576582588380',
  appId: '1:576582588380:android:e63c0354b1f0c980466119'
};

const FIRESTORE_DATABASE_ID = 'ai-studio-android-anyfilm-294488e8-5218-4b27-b4e8-7b78cb2eef9e';
const TMDB_KEYS = [
  '15d2ea6d0dc1d476efbca3eba2b9bbfb',
  '3e20e76d6d210b6cb128d17d233b64dc'
];
const TMDB_IMG = 'https://image.tmdb.org/t/p/';
const FALLBACK_POSTER = 'assets/favicon.png';

const nativeBridge = window.DmxPlayNativeBridge || window.AnyFilmNativeBridge || null;
const hasNativeBridge = Boolean(nativeBridge);
if (hasNativeBridge) {
  document.body.classList.add('in-app-mode');
}

const firebaseApp = initializeApp(FIREBASE_CONFIG);
const auth = getAuth(firebaseApp);
const db = getFirestore(firebaseApp, FIRESTORE_DATABASE_ID);
const googleProvider = new GoogleAuthProvider();

const EXPLORE_GENRES = [
  { id: 0, name: 'All Genres' },
  { id: 28, name: 'Action' },
  { id: 878, name: 'Sci-Fi' },
  { id: 18, name: 'Drama' },
  { id: 35, name: 'Comedy' },
  { id: 53, name: 'Thriller' },
  { id: 16, name: 'Animation' },
  { id: 27, name: 'Horror' },
  { id: 10749, name: 'Romance' }
];

const OTT_PROVIDERS = [
  { id: 0, name: 'All Platforms' },
  { id: 8, name: 'Netflix' },
  { id: 9, name: 'Prime Video' },
  { id: 337, name: 'Disney+' },
  { id: 1899, name: 'Max' },
  { id: 350, name: 'Apple TV+' }
];

const state = {
  currentUser: null,
  cloudProfile: null,
  watchlist: [],
  history: [],
  popularActors: [],
  activeTab: 'home',
  exploreType: 'all',
  exploreGenreId: 0,
  exploreOttId: 0,
  favOttFilter: 0,
  heroItem: null,
  currentDetail: null,
  currentSeasons: [],
  selectedSeason: 1,
  selectedResourceId: null,
  currentActorProfile: null,
  actorFilterType: 'all',
  actorSort: 'popular',
  playerItem: null,
  playerSeason: 1,
  playerEpisode: 1,
  hlsInstance: null,
  lastHistorySyncMs: 0,
  themeMode: localStorage.getItem('dmxplay_theme') || 'auto',
  bridgeUrl: detectInitialBridgeUrl(),
  bridgeConnected: false,
  unsubProfile: null,
  unsubWatchlist: null,
  unsubHistory: null
};

function detectInitialBridgeUrl() {
  if (hasNativeBridge || window.location.port === '3000') {
    return window.location.origin.startsWith('http')
      ? window.location.origin
      : 'http://127.0.0.1:3000';
  }
  return localStorage.getItem('dmxplay_bridge_url') || localStorage.getItem('anyfilm_bridge_url') || '';
}

const el = {
  authArea: document.getElementById('authArea'),
  googleSignInBtn: document.getElementById('googleSignInBtn'),
  themeToggleBtn: document.getElementById('themeToggleBtn'),
  themeIcon: document.getElementById('themeIcon'),
  themeLabel: document.getElementById('themeLabel'),
  themeColorMeta: document.getElementById('themeColorMeta'),
  bridgeSettingsBtn: document.getElementById('bridgeSettingsBtn'),
  bridgeDot: document.getElementById('bridgeDot'),
  bridgeLabel: document.getElementById('bridgeLabel'),
  brandHomeBtn: document.getElementById('brandHomeBtn'),
  mobileBrandBtn: document.getElementById('mobileBrandBtn'),
  typeFilterSelect: document.getElementById('typeFilterSelect'),
  searchForm: document.getElementById('searchForm'),
  searchInput: document.getElementById('searchInput'),
  clearSearchBtn: document.getElementById('clearSearchBtn'),
  heroSection: document.getElementById('heroSection'),
  heroBackdrop: document.getElementById('heroBackdrop'),
  heroModeBadge: document.getElementById('heroModeBadge'),
  heroRatingBadge: document.getElementById('heroRatingBadge'),
  heroYearBadge: document.getElementById('heroYearBadge'),
  heroGenreBadge: document.getElementById('heroGenreBadge'),
  heroTitle: document.getElementById('heroTitle'),
  heroDesc: document.getElementById('heroDesc'),
  heroWatchBtn: document.getElementById('heroWatchBtn'),
  heroWatchlistBtn: document.getElementById('heroWatchlistBtn'),
  statusBanner: document.getElementById('statusBanner'),
  statusBannerTitle: document.getElementById('statusBannerTitle'),
  statusBannerSubtitle: document.getElementById('statusBannerSubtitle'),
  resetViewBtn: document.getElementById('resetViewBtn'),
  contextualFilters: document.getElementById('contextualFilters'),
  continueSection: document.getElementById('continueSection'),
  continueRail: document.getElementById('continueRail'),
  sidebarContinueList: document.getElementById('sidebarContinueList'),
  catalogContainer: document.getElementById('catalogContainer'),
  apkSection: document.getElementById('apk-section'),
  detailModal: document.getElementById('detailModal'),
  closeDetailBtn: document.getElementById('closeDetailBtn'),
  detailBackdropImg: document.getElementById('detailBackdropImg'),
  detailPosterImg: document.getElementById('detailPosterImg'),
  detailTitle: document.getElementById('detailTitle'),
  detailBadges: document.getElementById('detailBadges'),
  detailOverview: document.getElementById('detailOverview'),
  detailPlayBtn: document.getElementById('detailPlayBtn'),
  detailWatchlistBtn: document.getElementById('detailWatchlistBtn'),
  detailSourcesBlock: document.getElementById('detailSourcesBlock'),
  detailSourcesList: document.getElementById('detailSourcesList'),
  detailEpisodesBlock: document.getElementById('detailEpisodesBlock'),
  detailSeasonsList: document.getElementById('detailSeasonsList'),
  detailEpisodesGrid: document.getElementById('detailEpisodesGrid'),
  detailCastBlock: document.getElementById('detailCastBlock'),
  detailCastRail: document.getElementById('detailCastRail'),
  actorModal: document.getElementById('actorModal'),
  closeActorBtn: document.getElementById('closeActorBtn'),
  actorPortraitImg: document.getElementById('actorPortraitImg'),
  actorKnownForBadge: document.getElementById('actorKnownForBadge'),
  actorNameTitle: document.getElementById('actorNameTitle'),
  actorFacts: document.getElementById('actorFacts'),
  actorBioText: document.getElementById('actorBioText'),
  actorPhotosBlock: document.getElementById('actorPhotosBlock'),
  actorPhotosRail: document.getElementById('actorPhotosRail'),
  actorCreditsHeading: document.getElementById('actorCreditsHeading'),
  actorTypeFilterRow: document.getElementById('actorTypeFilterRow'),
  actorSortRow: document.getElementById('actorSortRow'),
  actorCreditsGrid: document.getElementById('actorCreditsGrid'),
  playerModal: document.getElementById('playerModal'),
  closePlayerBtn: document.getElementById('closePlayerBtn'),
  playerTitle: document.getElementById('playerTitle'),
  playerSubtitleMeta: document.getElementById('playerSubtitleMeta'),
  qualitySelect: document.getElementById('qualitySelect'),
  subtitleSelect: document.getElementById('subtitleSelect'),
  playerLoader: document.getElementById('playerLoader'),
  videoPlayer: document.getElementById('videoPlayer'),
  youtubePlayer: document.getElementById('youtubePlayer'),
  playerFallback: document.getElementById('playerFallback'),
  openBridgeFromPlayerBtn: document.getElementById('openBridgeFromPlayerBtn'),
  playerSyncStatus: document.getElementById('playerSyncStatus'),
  customStreamInput: document.getElementById('customStreamInput'),
  playCustomStreamBtn: document.getElementById('playCustomStreamBtn'),
  bridgeModal: document.getElementById('bridgeModal'),
  closeBridgeModalBtn: document.getElementById('closeBridgeModalBtn'),
  bridgeUrlInput: document.getElementById('bridgeUrlInput'),
  bridgeTestResult: document.getElementById('bridgeTestResult'),
  saveBridgeBtn: document.getElementById('saveBridgeBtn'),
  useWebCatalogBtn: document.getElementById('useWebCatalogBtn'),
  toastBox: document.getElementById('toastBox')
};

function waveformLoaderHtml(caption = 'Loading...') {
  return `
    <div class="loader-center">
      <div class="dmx-waveform-loader" aria-label="Loading">
        <div class="dmx-ring"></div>
        <div class="dmx-core"><span></span><span></span><span></span><span></span><span></span></div>
      </div>
      <span class="dmx-loader-caption">${caption}</span>
    </div>`;
}

// Theme Manager
function resolveIsLight(mode) {
  if (mode === 'light') return true;
  if (mode === 'dark') return false;
  return window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches;
}

function applyThemeMode(mode, persist = true) {
  const valid = ['auto', 'light', 'dark'].includes(mode) ? mode : 'auto';
  state.themeMode = valid;
  if (persist) localStorage.setItem('dmxplay_theme', valid);
  document.documentElement.dataset.theme = valid;

  const isLight = resolveIsLight(valid);
  if (el.themeColorMeta) {
    el.themeColorMeta.setAttribute('content', isLight ? '#F1F5FA' : '#081014');
  }
  if (el.themeIcon && el.themeLabel) {
    if (valid === 'light') {
      el.themeIcon.innerHTML = '&#9728;';
      el.themeLabel.textContent = 'Light';
    } else if (valid === 'dark') {
      el.themeIcon.innerHTML = '&#9790;';
      el.themeLabel.textContent = 'Dark';
    } else {
      el.themeIcon.innerHTML = '&#9680;';
      el.themeLabel.textContent = 'Auto';
    }
  }
}

applyThemeMode(state.themeMode, false);
if (window.matchMedia) {
  window.matchMedia('(prefers-color-scheme: light)').addEventListener('change', () => {
    if (state.themeMode === 'auto') applyThemeMode('auto', false);
  });
}

function showToast(msg) {
  el.toastBox.textContent = msg;
  el.toastBox.classList.remove('hidden');
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => el.toastBox.classList.add('hidden'), 3200);
}

function sanitizeId(raw) {
  const cleaned = String(raw || '').replace(/[^a-zA-Z0-9_\-]/g, '_');
  return (cleaned || 'item').slice(0, 128);
}

function stripProviderPrefix(raw) {
  return String(raw || '').replace(/^(moviebox|anifam|castle|mxplayer|tmdb)_/, '');
}

function sanitizeProvider(raw, allowTmdb = true) {
  const val = String(raw || 'moviebox').toLowerCase();
  if (['moviebox', 'anifam', 'castle', 'mxplayer'].includes(val)) return val;
  if (allowTmdb && val === 'tmdb') return 'tmdb';
  return 'moviebox';
}

function normalizeBridgeItem(item, fallbackProvider = 'moviebox') {
  if (!item) return null;
  const rawId = String(item.subjectId || item.id || '');
  if (!rawId) return null;
  const subjectType = Number(item.subjectType ?? item.type ?? 1);
  const isTvShow = Boolean(item.isTvShow) || subjectType === 2 || subjectType === 3 || subjectType === 5;
  const provider = item.provider || (rawId.startsWith('tmdb_') ? 'tmdb' : fallbackProvider);
  return {
    subjectId: stripProviderPrefix(rawId),
    provider: sanitizeProvider(provider, true),
    name: String(item.title || item.name || 'Untitled').slice(0, 200),
    poster: String(item.poster || item.cover || item.originalPoster || FALLBACK_POSTER).slice(0, 1000),
    backdrop: String(item.backdrop || item.horizontalPoster || item.poster || item.cover || FALLBACK_POSTER),
    description: String(item.description || item.overview || ''),
    rating: item.rating || item.score ? String(item.rating || item.score).slice(0, 20) : '',
    year: item.year || item.releaseTime ? String(item.year || item.releaseTime).slice(0, 4) : '',
    isTvShow,
    genres: Array.isArray(item.genres) ? item.genres : []
  };
}

function normalizeTmdbItem(item, forceTv = null) {
  if (!item || !item.id) return null;
  const mediaType = forceTv === true ? 'tv' : forceTv === false ? 'movie' : (item.media_type || (item.first_air_date ? 'tv' : 'movie'));
  const isTvShow = mediaType === 'tv';
  const name = (isTvShow ? item.name || item.original_name : item.title || item.original_title) || '';
  if (!name) return null;
  const poster = item.poster_path
    ? `${TMDB_IMG}w500${item.poster_path}`
    : (item.backdrop_path ? `${TMDB_IMG}w500${item.backdrop_path}` : FALLBACK_POSTER);
  const backdrop = item.backdrop_path ? `${TMDB_IMG}w1280${item.backdrop_path}` : poster;
  const dateStr = isTvShow ? item.first_air_date : item.release_date;
  const ratingVal = Number(item.vote_average || 0);
  return {
    subjectId: String(item.id),
    provider: 'tmdb',
    name: name.slice(0, 200),
    poster,
    backdrop,
    description: String(item.overview || ''),
    rating: ratingVal > 0 ? ratingVal.toFixed(1) : '',
    year: dateStr && dateStr.length >= 4 ? dateStr.slice(0, 4) : '',
    isTvShow,
    popularity: Number(item.popularity || 0),
    genres: []
  };
}

function isInWatchlist(item) {
  if (!item) return false;
  const sid = stripProviderPrefix(item.subjectId);
  return state.watchlist.some((w) => stripProviderPrefix(w.subjectId) === sid);
}

// Networking
async function fetchBridgeJson(path) {
  if (!state.bridgeUrl) throw new Error('Bridge not configured');
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 9000);
  try {
    const res = await fetch(`${state.bridgeUrl}${path}`, { signal: controller.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

async function fetchTmdbJson(endpoint, params = '') {
  for (const key of TMDB_KEYS) {
    try {
      const sep = params ? `&${params}` : '';
      const res = await fetch(`https://api.themoviedb.org/3/${endpoint}?api_key=${key}${sep}`);
      if (res.ok) return await res.json();
    } catch (_) {}
  }
  throw new Error('TMDB unavailable');
}

async function detectBridge() {
  if (!state.bridgeUrl) {
    state.bridgeConnected = false;
    updateBridgeIndicator();
    return false;
  }
  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 2800);
    const res = await fetch(`${state.bridgeUrl}/trending`, { signal: controller.signal });
    clearTimeout(timer);
    state.bridgeConnected = res.ok;
  } catch (_) {
    state.bridgeConnected = false;
  }
  updateBridgeIndicator();
  return state.bridgeConnected;
}

function updateBridgeIndicator() {
  if (state.bridgeConnected) {
    el.bridgeDot.classList.add('connected');
    el.bridgeLabel.textContent = 'DMXplay+ Bridge Live';
    el.heroModeBadge.innerHTML = '&#128293; Now Popular • Bridge Live';
  } else {
    el.bridgeDot.classList.remove('connected');
    el.bridgeLabel.textContent = 'Web Catalog';
    el.heroModeBadge.innerHTML = '&#128293; Now Popular';
  }
}

// Auth & Cloud Sync
function renderAuthArea() {
  if (!state.currentUser) {
    el.authArea.innerHTML = `
      <button class="btn-signin" id="googleSignInBtn">
        <svg viewBox="0 0 24 24" class="google-g" aria-hidden="true">
          <path fill="#EA4335" d="M12 10.2v3.9h5.4c-.2 1.3-1.6 3.8-5.4 3.8-3.3 0-6-2.7-6-6s2.7-6 6-6c1.9 0 3.1.8 3.8 1.5l2.6-2.5C16.7 3.3 14.6 2.4 12 2.4 6.7 2.4 2.4 6.7 2.4 12s4.3 9.6 9.6 9.6c5.5 0 9.2-3.9 9.2-9.4 0-.6-.1-1.1-.2-1.6H12z"/>
        </svg>
        <span>Sign In</span>
      </button>`;
    document.getElementById('googleSignInBtn').addEventListener('click', handleSignIn);
    return;
  }

  const name = state.cloudProfile?.displayName || state.currentUser.displayName || 'User';
  const photo = state.cloudProfile?.photoUrl || state.currentUser.photoURL || '';
  const initial = name.charAt(0).toUpperCase();
  const avatarHtml = photo
    ? `<img src="${photo}" alt="${name}" class="user-avatar" />`
    : `<span class="user-avatar">${initial}</span>`;

  el.authArea.innerHTML = `
    <button class="user-pill" id="userAccountBtn" title="View Profile">
      ${avatarHtml}
      <span>${name.split(' ')[0]}</span>
    </button>`;

  document.getElementById('userAccountBtn').addEventListener('click', () => {
    loadTabCatalog('profile');
  });
}

async function handleSignIn() {
  if (hasNativeBridge) {
    hydrateFromNativeBridge();
    showToast('Connected via DMXplay+ Android Account');
    return;
  }
  try {
    await signInWithPopup(auth, googleProvider);
  } catch (err) {
    if (err?.code === 'auth/popup-blocked' || err?.code === 'auth/operation-not-supported-in-this-browser') {
      await signInWithRedirect(auth, googleProvider).catch((e) => showToast(e.message || 'Sign-in failed'));
    } else if (err?.code !== 'auth/popup-closed-by-user') {
      showToast(err?.message || 'Google Sign-In failed');
    }
  }
}

async function ensureUserProfileDoc(user) {
  const ref = doc(db, 'users', user.uid);
  const snap = await getDoc(ref);
  if (!snap.exists()) {
    const payload = {
      userId: user.uid,
      displayName: (user.displayName || 'DMXplay+ Viewer').slice(0, 80),
      activeProvider: 'moviebox',
      defaultStreamQuality: 'Auto',
      localIso: 'US',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    };
    if (user.email) payload.email = user.email.slice(0, 160);
    if (user.photoURL) payload.photoUrl = user.photoURL.slice(0, 500);
    await setDoc(ref, payload);
  }
}

function attachFirestoreListeners(user) {
  detachFirestoreListeners();
  ensureUserProfileDoc(user).catch(() => {});

  state.unsubProfile = onSnapshot(doc(db, 'users', user.uid), (snap) => {
    if (snap.exists()) {
      state.cloudProfile = snap.data();
      renderAuthArea();
      if (state.activeTab === 'profile' || state.activeTab === 'settings') renderProfileOrSettings(state.activeTab);
    }
  });

  state.unsubWatchlist = onSnapshot(collection(db, 'users', user.uid, 'watchlist'), (snap) => {
    const items = [];
    snap.forEach((d) => items.push({ docId: d.id, ...d.data() }));
    items.sort((a, b) => (b.updatedAt?.toMillis?.() || 0) - (a.updatedAt?.toMillis?.() || 0));
    state.watchlist = items;
    refreshSyncViews();
  });

  state.unsubHistory = onSnapshot(collection(db, 'users', user.uid, 'history'), (snap) => {
    const items = [];
    snap.forEach((d) => items.push({ docId: d.id, ...d.data() }));
    items.sort((a, b) => (b.updatedAt?.toMillis?.() || 0) - (a.updatedAt?.toMillis?.() || 0));
    state.history = items;
    refreshSyncViews();
  });
}

function detachFirestoreListeners() {
  state.unsubProfile?.();
  state.unsubWatchlist?.();
  state.unsubHistory?.();
  state.unsubProfile = null;
  state.unsubWatchlist = null;
  state.unsubHistory = null;
}

function hydrateFromNativeBridge() {
  if (!hasNativeBridge) return;
  try {
    const profileJson = JSON.parse(nativeBridge.getAuthProfileJson() || '{}');
    if (profileJson.themeMode && !localStorage.getItem('dmxplay_theme')) {
      applyThemeMode(profileJson.themeMode, false);
    }
    if (profileJson.uid) {
      state.currentUser = {
        uid: profileJson.uid,
        displayName: profileJson.displayName,
        email: profileJson.email,
        photoURL: profileJson.photoUrl
      };
      state.cloudProfile = profileJson;
    }
    const synced = JSON.parse(nativeBridge.getSyncedStateJson() || '{}');
    if (Array.isArray(synced.watchlist)) {
      state.watchlist = synced.watchlist.map((w) => ({
        docId: w.id,
        subjectId: stripProviderPrefix(w.subjectId || w.id),
        provider: sanitizeProvider(String(w.id || '').split('_')[0], true),
        name: w.name,
        poster: w.poster || FALLBACK_POSTER,
        isTvShow: Boolean(w.isTvShow),
        rating: w.rating || '',
        year: w.year || ''
      }));
    }
    if (Array.isArray(synced.history)) {
      state.history = synced.history.map((h) => ({
        docId: String(h.id),
        subjectId: stripProviderPrefix(h.subjectId),
        provider: sanitizeProvider(String(h.subjectId || '').split('_')[0], true),
        name: h.name,
        poster: h.poster || FALLBACK_POSTER,
        isTvShow: Boolean(h.isTvShow),
        season: Number(h.season || 1),
        episode: Number(h.episode || 1),
        seeTime: Number(h.seeTime || 0),
        totalTime: Number(h.totalTime || 0)
      }));
    }
    renderAuthArea();
    refreshSyncViews();
  } catch (e) {
    console.warn('Native bridge hydration error:', e);
  }
}

async function toggleWatchlistItem(item) {
  if (!item) return;
  const cleanSubjectId = stripProviderPrefix(item.subjectId);
  const provider = sanitizeProvider(item.provider, true);
  const docId = sanitizeId(`${provider}_${cleanSubjectId}`);
  const currentlySaved = isInWatchlist(item);

  if (hasNativeBridge) {
    nativeBridge.syncWatchlist(
      cleanSubjectId,
      provider,
      String(item.name || 'Untitled').slice(0, 200),
      String(item.poster || '').slice(0, 1000),
      Boolean(item.isTvShow),
      item.rating ? String(item.rating).slice(0, 20) : '',
      item.year ? String(item.year).slice(0, 20) : '',
      !currentlySaved
    );
    showToast(currentlySaved ? 'Removed from Favourites' : 'Added to Favourites');
    setTimeout(hydrateFromNativeBridge, 450);
    return;
  }

  if (!state.currentUser) {
    showToast('Sign in with Google to sync Favourites');
    handleSignIn();
    return;
  }

  try {
    if (currentlySaved) {
      const matching = state.watchlist.filter((w) => stripProviderPrefix(w.subjectId) === cleanSubjectId);
      await Promise.all(
        (matching.length ? matching.map((m) => m.docId) : [docId])
          .map((id) => deleteDoc(doc(db, 'users', state.currentUser.uid, 'watchlist', id)))
      );
      showToast('Removed from Favourites');
    } else {
      const ref = doc(db, 'users', state.currentUser.uid, 'watchlist', docId);
      const snap = await getDoc(ref);
      const mutable = {
        provider,
        name: String(item.name || 'Untitled').slice(0, 200),
        poster: String(item.poster || FALLBACK_POSTER).slice(0, 1000),
        isTvShow: Boolean(item.isTvShow),
        updatedAt: serverTimestamp()
      };
      if (item.rating) mutable.rating = String(item.rating).slice(0, 20);
      if (item.year) mutable.year = String(item.year).slice(0, 20);

      if (snap.exists()) {
        await updateDoc(ref, mutable);
      } else {
        await setDoc(ref, { subjectId: cleanSubjectId, ...mutable, createdAt: serverTimestamp() });
      }
      showToast('Saved to Favourites');
    }
  } catch (err) {
    showToast('Cloud sync failed — check connection');
  }
}

async function saveWatchHistory(item, season, episode, seeTimeMs, totalTimeMs) {
  if (!item) return;
  const cleanSubjectId = stripProviderPrefix(item.subjectId);
  const provider = sanitizeProvider(item.provider, true);
  const safeSeason = Math.max(0, Math.min(200, Math.floor(Number(season || 1))));
  const safeEpisode = Math.max(0, Math.min(5000, Math.floor(Number(episode || 1))));
  const safeSee = Math.max(0, Math.floor(Number(seeTimeMs || 0)));
  const safeTotal = Math.max(0, Math.floor(Number(totalTimeMs || 0)));

  if (hasNativeBridge) {
    nativeBridge.syncHistory(
      cleanSubjectId,
      provider,
      String(item.name || 'Untitled').slice(0, 200),
      String(item.poster || '').slice(0, 1000),
      Boolean(item.isTvShow),
      safeSeason,
      safeEpisode,
      safeSee,
      safeTotal
    );
    return;
  }
  if (!state.currentUser) return;

  const historyId = sanitizeId(
    item.isTvShow ? `${provider}_${cleanSubjectId}_S${safeSeason}_E${safeEpisode}` : `${provider}_${cleanSubjectId}`
  );
  const ref = doc(db, 'users', state.currentUser.uid, 'history', historyId);

  try {
    const snap = await getDoc(ref);
    const mutable = {
      provider,
      name: String(item.name || 'Untitled').slice(0, 200),
      poster: String(item.poster || FALLBACK_POSTER).slice(0, 1000),
      isTvShow: Boolean(item.isTvShow),
      season: safeSeason,
      episode: safeEpisode,
      seeTime: safeSee,
      totalTime: safeTotal,
      updatedAt: serverTimestamp()
    };
    if (snap.exists()) await updateDoc(ref, mutable);
    else await setDoc(ref, { subjectId: cleanSubjectId, ...mutable, createdAt: serverTimestamp() });
    el.playerSyncStatus.textContent = 'Progress synced to cloud';
  } catch (_) {}
}

async function removeHistoryEntry(docId) {
  if (!state.currentUser || !docId) return;
  try {
    await deleteDoc(doc(db, 'users', state.currentUser.uid, 'history', docId));
    showToast('Removed from Continue Watching');
  } catch (_) {}
}

function refreshSyncViews() {
  renderContinueRail();
  renderSidebarContinue();
  updateWatchlistButtons();
  if (state.activeTab === 'watchlist') renderWatchlistTab();
  if (state.activeTab === 'history') renderHistoryTab();
  if (state.activeTab === 'profile' || state.activeTab === 'settings') renderProfileOrSettings(state.activeTab);
}

function updateWatchlistButtons() {
  if (state.heroItem) {
    el.heroWatchlistBtn.innerHTML = isInWatchlist(state.heroItem)
      ? '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 16.2L4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4L9 16.2z"/></svg><span>In Favourites</span>'
      : '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"/></svg><span>Favourites</span>';
  }
  if (state.currentDetail) {
    el.detailWatchlistBtn.textContent = isInWatchlist(state.currentDetail) ? '✓ In Favourites' : '+ Favourites';
  }
}

function setHeroItem(item) {
  if (!item) return;
  state.heroItem = item;
  el.heroBackdrop.style.backgroundImage = `url('${item.backdrop || item.poster}')`;
  el.heroTitle.textContent = item.name;
  el.heroDesc.textContent = item.description || 'Stream in crisp HD across dmxplay.site and Android with live watch progress sync.';
  el.heroRatingBadge.textContent = item.rating ? `★ ${item.rating}` : '★ HD';
  el.heroYearBadge.textContent = item.year || (item.isTvShow ? 'Series' : 'Movie');
  el.heroGenreBadge.textContent = item.isTvShow ? 'Series' : 'Cinema';
  updateWatchlistButtons();
}

function createMediaCard(item, options = {}) {
  const card = document.createElement('article');
  card.className = 'media-card';
  const progressPct = options.totalTime > 0
    ? Math.min(100, Math.round((options.seeTime / options.totalTime) * 100))
    : 0;
  const epLabel = options.subtitle || (item.year || (item.isTvShow ? 'Series' : 'Movie'));

  card.innerHTML = `
    <div class="media-poster-wrap">
      <img class="media-poster" src="${item.poster || FALLBACK_POSTER}" alt="${item.name}" loading="lazy" onerror="this.src='${FALLBACK_POSTER}'" />
      ${item.rating ? `<span class="media-badge-rating">★ ${item.rating}</span>` : ''}
      <span class="media-badge-type">${item.isTvShow ? 'Series' : 'HD'}</span>
      ${progressPct > 0 ? `<div class="media-progress-bar"><div class="media-progress-fill" style="width:${progressPct}%"></div></div>` : ''}
    </div>
    ${options.removableDocId && !hasNativeBridge ? `<button class="card-remove-btn" title="Remove" aria-label="Remove">&times;</button>` : ''}
    <div class="media-card-body">
      <h3 class="media-card-title">${item.name}</h3>
      <p class="media-card-sub">${epLabel}</p>
    </div>`;

  card.addEventListener('click', (e) => {
    if (e.target.closest('.card-remove-btn')) {
      e.stopPropagation();
      removeHistoryEntry(options.removableDocId);
      return;
    }
    if (options.resumeDirectly) {
      openPlayer(item, options.season || 1, options.episode || 1, options.seeTime || 0);
    } else {
      openDetailModal(item);
    }
  });
  return card;
}

function getDeduplicatedHistory() {
  const seen = new Set();
  const deduped = [];
  for (const h of state.history) {
    const key = stripProviderPrefix(h.subjectId);
    if (!seen.has(key)) {
      seen.add(key);
      deduped.push(h);
    }
  }
  return deduped;
}

function renderSidebarContinue() {
  const deduped = getDeduplicatedHistory();
  if (!deduped.length) {
    el.sidebarContinueList.innerHTML = '<div class="sidebar-continue-empty">Sign in or watch a title to resume anytime across Galaxy & web.</div>';
    return;
  }
  el.sidebarContinueList.innerHTML = '';
  deduped.slice(0, 3).forEach((h) => {
    const row = document.createElement('div');
    row.className = 'sidebar-mini-item';
    const sub = h.isTvShow ? `Episode ${h.episode || 1}` : 'Resume Movie';
    row.innerHTML = `
      <img src="${h.poster || FALLBACK_POSTER}" alt="${h.name}" class="sidebar-mini-thumb" onerror="this.src='${FALLBACK_POSTER}'" />
      <div class="sidebar-mini-meta">
        <strong>${h.name}</strong>
        <span>${sub}</span>
      </div>
      <span class="sidebar-mini-play" aria-hidden="true">
        <svg viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>
      </span>`;
    row.addEventListener('click', () => openPlayer(h, h.season || 1, h.episode || 1, h.seeTime || 0));
    el.sidebarContinueList.appendChild(row);
  });
}

function renderContinueRail() {
  const deduped = getDeduplicatedHistory();
  if (!deduped.length) {
    el.continueSection.classList.add('hidden');
    return;
  }
  el.continueSection.classList.remove('hidden');
  el.continueRail.innerHTML = '';
  deduped.slice(0, 12).forEach((h) => {
    const sub = h.isTvShow ? `S${h.season || 1} • E${h.episode || 1}` : 'Resume Movie';
    el.continueRail.appendChild(createMediaCard(h, {
      subtitle: sub,
      seeTime: h.seeTime,
      totalTime: h.totalTime,
      season: h.season || 1,
      episode: h.episode || 1,
      resumeDirectly: true,
      removableDocId: h.docId
    }));
  });
}

async function ensurePopularActorsLoaded() {
  if (state.popularActors.length) return state.popularActors;
  try {
    const res = await fetchTmdbJson('person/popular', 'language=en-US&page=1');
    state.popularActors = (res.results || [])
      .filter((p) => p.profile_path)
      .slice(0, 15)
      .map((p) => ({
        personId: p.id,
        name: p.name,
        knownFor: p.known_for_department || 'Acting',
        profileUrl: `${TMDB_IMG}w185${p.profile_path}`
      }));
  } catch (_) {}
  return state.popularActors;
}

function createSpotlightActorsSection() {
  if (!state.popularActors.length) return null;
  const sec = document.createElement('section');
  sec.className = 'catalog-section';
  sec.innerHTML = `
    <div class="section-header">
      <div class="section-title-group">
        <span class="section-accent"></span>
        <h2>Spotlight Actors</h2>
      </div>
      <span class="cast-hint">Tap for bio &amp; movies</span>
    </div>
    <div class="actors-rail"></div>`;
  const rail = sec.querySelector('.actors-rail');
  state.popularActors.forEach((actor) => {
    const btn = document.createElement('button');
    btn.className = 'actor-chip-card';
    btn.innerHTML = `
      <img src="${actor.profileUrl}" alt="${actor.name}" loading="lazy" onerror="this.src='${FALLBACK_POSTER}'" />
      <strong>${actor.name}</strong>
      <span>${actor.knownFor}</span>`;
    btn.addEventListener('click', () => openActorModal(actor.name, actor.personId, actor.profileUrl));
    rail.appendChild(btn);
  });
  return sec;
}

function renderSections(sections, useGrid = false, includeActors = false) {
  el.catalogContainer.innerHTML = '';
  if (includeActors) {
    const actorSec = createSpotlightActorsSection();
    if (actorSec) el.catalogContainer.appendChild(actorSec);
  }
  if (!sections.length) {
    const empty = document.createElement('div');
    empty.className = 'empty-state';
    empty.textContent = 'No titles found in this section yet.';
    el.catalogContainer.appendChild(empty);
    return;
  }
  sections.forEach((sec) => {
    const sectionEl = document.createElement('section');
    sectionEl.className = 'catalog-section';
    sectionEl.innerHTML = `
      <div class="section-header">
        <div class="section-title-group">
          <span class="section-accent"></span>
          <h2>${sec.title}</h2>
        </div>
      </div>
      <div class="${useGrid ? 'cards-grid' : 'cards-rail'}"></div>`;
    const listContainer = sectionEl.lastElementChild;
    sec.items.forEach((item) => listContainer.appendChild(createMediaCard(item)));
    el.catalogContainer.appendChild(sectionEl);
  });
}

// Catalog & Page Loaders
async function loadTabCatalog(tab) {
  state.activeTab = tab;
  document.querySelectorAll('.sidebar-link, .mobile-nav-btn').forEach((b) => {
    b.classList.toggle('active', b.dataset.tab === tab);
  });

  if (['all', 'movies', 'series', 'anime', 'asian'].includes(tab) && el.typeFilterSelect) {
    el.typeFilterSelect.value = tab === 'all' ? 'all' : tab;
  }

  el.contextualFilters.classList.add('hidden');
  el.contextualFilters.innerHTML = '';
  el.heroSection.classList.toggle('hidden', ['explore', 'watchlist', 'profile', 'settings', 'history'].includes(tab));

  if (tab === 'apk') {
    el.heroSection.classList.remove('hidden');
    el.apkSection.scrollIntoView({ behavior: 'smooth' });
    return;
  }

  if (tab === 'watchlist') {
    el.statusBanner.classList.remove('hidden');
    el.statusBannerTitle.textContent = 'Favourites';
    el.statusBannerSubtitle.textContent = 'Your cloud-synced movies & TV shows across Galaxy and Web';
    renderWatchlistTab();
    return;
  }

  if (tab === 'history') {
    el.statusBanner.classList.remove('hidden');
    el.statusBannerTitle.textContent = 'Continue Watching';
    el.statusBannerSubtitle.textContent = 'Pick up right where you left off';
    renderHistoryTab();
    return;
  }

  if (tab === 'profile' || tab === 'settings') {
    el.statusBanner.classList.remove('hidden');
    el.statusBannerTitle.textContent = tab === 'profile' ? 'DMXplay+ Profile' : 'DMXplay+ Settings';
    el.statusBannerSubtitle.textContent = 'Cloud account, adaptive Samsung One UI appearance, and Local Server Bridge';
    renderProfileOrSettings(tab);
    return;
  }

  if (tab === 'explore') {
    el.statusBanner.classList.remove('hidden');
    el.statusBannerTitle.textContent = 'Explore Cinema, Series & Stars';
    el.statusBannerSubtitle.textContent = 'Filter by type, genre, or OTT platform';
    renderExploreFilters();
    await loadExploreDiscovery();
    return;
  }

  el.statusBanner.classList.add('hidden');
  el.catalogContainer.innerHTML = waveformLoaderHtml('Loading DMXplay+ titles...');

  try {
    await ensurePopularActorsLoaded();
    if (state.bridgeConnected && ['home', 'movies', 'series', 'anime', 'asian'].includes(tab)) {
      await loadBridgeCatalog(tab);
    } else {
      await loadTmdbCatalog(tab);
    }
  } catch (err) {
    state.bridgeConnected = false;
    updateBridgeIndicator();
    await loadTmdbCatalog(tab);
  }
}

async function loadBridgeCatalog(tab) {
  const sections = [];
  if (tab === 'home') {
    const [trendRes, discRes] = await Promise.allSettled([
      fetchBridgeJson('/trending'),
      fetchBridgeJson('/discovery')
    ]);
    const trending = trendRes.status === 'fulfilled'
      ? (trendRes.value.data || []).map((i) => normalizeBridgeItem(i)).filter(Boolean)
      : [];
    const discovery = discRes.status === 'fulfilled'
      ? (discRes.value.data || []).map((i) => normalizeBridgeItem(i)).filter(Boolean)
      : [];
    if (trending.length) {
      setHeroItem(trending[0]);
      sections.push({ title: 'You might like', items: trending });
    }
    if (discovery.length) sections.push({ title: 'Top Discovery Picks', items: discovery });
    try {
      const mv = await fetchBridgeJson('/movies');
      const mvSecs = mv?.data?.sections || [];
      mvSecs.slice(0, 3).forEach((s) => {
        const items = (s.items || []).map((i) => normalizeBridgeItem(i)).filter(Boolean);
        if (items.length) sections.push({ title: s.title || 'Popular Movies', items });
      });
    } catch (_) {}
  } else {
    const endpointMap = { movies: '/movies', series: '/series', anime: '/anime', asian: '/asian' };
    const data = await fetchBridgeJson(endpointMap[tab] || '/movies');
    const rawSections = data?.data?.sections || [];
    rawSections.forEach((s) => {
      const items = (s.items || []).map((i) => normalizeBridgeItem(i)).filter(Boolean);
      if (items.length) sections.push({ title: s.title || tab.toUpperCase(), items });
    });
    if (!sections.length && Array.isArray(data?.data?.items)) {
      const items = data.data.items.map((i) => normalizeBridgeItem(i)).filter(Boolean);
      if (items.length) sections.push({ title: tab.toUpperCase(), items });
    }
    if (sections[0]?.items?.[0]) setHeroItem(sections[0].items[0]);
  }
  if (!sections.length) throw new Error('Empty bridge sections');
  renderSections(sections, tab !== 'home', tab === 'home');
}

async function loadTmdbCatalog(tab) {
  const sections = [];
  if (tab === 'home') {
    const [trend, movies, series, anime] = await Promise.all([
      fetchTmdbJson('trending/all/week', 'language=en-US'),
      fetchTmdbJson('discover/movie', 'sort_by=popularity.desc&page=1'),
      fetchTmdbJson('discover/tv', 'sort_by=popularity.desc&page=1'),
      fetchTmdbJson('discover/tv', 'sort_by=popularity.desc&with_genres=16&with_original_language=ja')
    ]);
    const tItems = (trend.results || []).map((r) => normalizeTmdbItem(r)).filter(Boolean);
    const mItems = (movies.results || []).map((r) => normalizeTmdbItem(r, false)).filter(Boolean);
    const sItems = (series.results || []).map((r) => normalizeTmdbItem(r, true)).filter(Boolean);
    const aItems = (anime.results || []).map((r) => normalizeTmdbItem(r, true)).filter(Boolean);
    if (tItems.length) {
      setHeroItem(tItems[0]);
      sections.push({ title: 'You might like', items: tItems });
    }
    if (mItems.length) sections.push({ title: 'Movies', items: mItems });
    if (sItems.length) sections.push({ title: 'Series', items: sItems });
    if (aItems.length) sections.push({ title: 'Anime Spotlight', items: aItems });
  } else if (tab === 'movies') {
    const res = await fetchTmdbJson('discover/movie', 'sort_by=popularity.desc&page=1');
    const items = (res.results || []).map((r) => normalizeTmdbItem(r, false)).filter(Boolean);
    if (items[0]) setHeroItem(items[0]);
    sections.push({ title: 'Movies', items });
  } else if (tab === 'series') {
    const res = await fetchTmdbJson('discover/tv', 'sort_by=popularity.desc&page=1');
    const items = (res.results || []).map((r) => normalizeTmdbItem(r, true)).filter(Boolean);
    if (items[0]) setHeroItem(items[0]);
    sections.push({ title: 'Series', items });
  } else if (tab === 'anime') {
    const res = await fetchTmdbJson('discover/tv', 'sort_by=popularity.desc&with_genres=16&with_original_language=ja');
    const items = (res.results || []).map((r) => normalizeTmdbItem(r, true)).filter(Boolean);
    if (items[0]) setHeroItem(items[0]);
    sections.push({ title: 'Anime Spotlight', items });
  } else if (tab === 'asian') {
    const res = await fetchTmdbJson('discover/tv', 'sort_by=popularity.desc&with_original_language=ko');
    const items = (res.results || []).map((r) => normalizeTmdbItem(r, true)).filter(Boolean);
    if (items[0]) setHeroItem(items[0]);
    sections.push({ title: 'Korean & Asian Dramas', items });
  }
  renderSections(sections, tab !== 'home', tab === 'home');
}

function renderExploreFilters() {
  el.contextualFilters.classList.remove('hidden');
  el.contextualFilters.innerHTML = `
    <div class="filter-row" id="exploreTypePills">
      ${['all', 'movies', 'series', 'anime'].map((t) => `<button class="pill-btn${state.exploreType === t ? ' active' : ''}" data-ex-type="${t}">${t === 'all' ? 'All' : t.charAt(0).toUpperCase() + t.slice(1)}</button>`).join('')}
    </div>
    <div class="filter-row" id="exploreGenrePills">
      ${EXPLORE_GENRES.map((g) => `<button class="pill-btn${state.exploreGenreId === g.id ? ' active' : ''}" data-ex-genre="${g.id}">${g.name}</button>`).join('')}
    </div>
    <div class="filter-row" id="exploreOttPills">
      ${OTT_PROVIDERS.map((o) => `<button class="pill-btn${state.exploreOttId === o.id ? ' active' : ''}" data-ex-ott="${o.id}">${o.name}</button>`).join('')}
    </div>`;

  el.contextualFilters.querySelectorAll('[data-ex-type]').forEach((b) => {
    b.addEventListener('click', () => {
      state.exploreType = b.dataset.exType;
      renderExploreFilters();
      loadExploreDiscovery();
    });
  });
  el.contextualFilters.querySelectorAll('[data-ex-genre]').forEach((b) => {
    b.addEventListener('click', () => {
      state.exploreGenreId = Number(b.dataset.exGenre);
      renderExploreFilters();
      loadExploreDiscovery();
    });
  });
  el.contextualFilters.querySelectorAll('[data-ex-ott]').forEach((b) => {
    b.addEventListener('click', () => {
      state.exploreOttId = Number(b.dataset.exOtt);
      renderExploreFilters();
      loadExploreDiscovery();
    });
  });
}

async function loadExploreDiscovery() {
  el.catalogContainer.innerHTML = waveformLoaderHtml('Discovering titles...');
  await ensurePopularActorsLoaded();
  try {
    const isTv = state.exploreType === 'series' || state.exploreType === 'anime';
    const isMovieOnly = state.exploreType === 'movies';
    const params = new URLSearchParams({ sort_by: 'popularity.desc', page: '1' });
    if (state.exploreType === 'anime') {
      params.set('with_genres', '16');
      params.set('with_original_language', 'ja');
    } else if (state.exploreGenreId > 0) {
      params.set('with_genres', String(state.exploreGenreId));
    }
    if (state.exploreOttId > 0) {
      params.set('with_watch_providers', String(state.exploreOttId));
      params.set('watch_region', 'US');
    }

    let items = [];
    if (isTv) {
      const res = await fetchTmdbJson('discover/tv', params.toString());
      items = (res.results || []).map((r) => normalizeTmdbItem(r, true)).filter(Boolean);
    } else if (isMovieOnly) {
      const res = await fetchTmdbJson('discover/movie', params.toString());
      items = (res.results || []).map((r) => normalizeTmdbItem(r, false)).filter(Boolean);
    } else {
      const [mRes, tRes] = await Promise.all([
        fetchTmdbJson('discover/movie', params.toString()),
        fetchTmdbJson('discover/tv', params.toString())
      ]);
      const m = (mRes.results || []).map((r) => normalizeTmdbItem(r, false)).filter(Boolean);
      const t = (tRes.results || []).map((r) => normalizeTmdbItem(r, true)).filter(Boolean);
      items = [...m.slice(0, 12), ...t.slice(0, 12)];
    }
    renderSections([{ title: 'Filtered Results', items }], true, true);
  } catch (_) {
    renderSections([], true, true);
  }
}

function renderWatchlistTab() {
  if (!state.watchlist.length) {
    el.catalogContainer.innerHTML = `<div class="empty-state">Your cloud Favourites list is empty. Tap <strong>+ Favourites</strong> on any movie or series to sync it across DMXplay+ Android and dmxplay.site.</div>`;
    return;
  }
  renderSections([{ title: `Favourites (${state.watchlist.length})`, items: state.watchlist }], true, false);
}

function renderHistoryTab() {
  if (!state.history.length) {
    el.catalogContainer.innerHTML = `<div class="empty-state">No watch history yet. Start watching any title to sync resume timestamps with Android.</div>`;
    return;
  }
  el.catalogContainer.innerHTML = '';
  const sectionEl = document.createElement('section');
  sectionEl.className = 'catalog-section';
  sectionEl.innerHTML = `<div class="section-header"><div class="section-title-group"><span class="section-accent"></span><h2>Continue Watching (${state.history.length})</h2></div></div><div class="cards-grid"></div>`;
  const grid = sectionEl.lastElementChild;
  state.history.forEach((h) => {
    grid.appendChild(createMediaCard(h, {
      subtitle: h.isTvShow ? `S${h.season || 1} • E${h.episode || 1}` : 'Resume Movie',
      seeTime: h.seeTime,
      totalTime: h.totalTime,
      season: h.season || 1,
      episode: h.episode || 1,
      resumeDirectly: true,
      removableDocId: h.docId
    }));
  });
  el.catalogContainer.appendChild(sectionEl);
}

function renderProfileOrSettings(tab) {
  const userName = state.cloudProfile?.displayName || state.currentUser?.displayName || 'Guest Viewer';
  const email = state.cloudProfile?.email || state.currentUser?.email || 'Sign in with Google for cloud sync';
  el.catalogContainer.innerHTML = `
    <div class="glass-panel-grid">
      <div class="glass-panel">
        <h3>${userName}</h3>
        <p>${email}</p>
        <div class="stat-pills" style="margin-bottom:16px;">
          <span class="stat-pill">&#9829; ${state.watchlist.length} Favourites</span>
          <span class="stat-pill">&#9654; ${state.history.length} History</span>
          <span class="stat-pill">${state.bridgeConnected ? '● Bridge Live' : '○ Web Catalog'}</span>
        </div>
        ${state.currentUser
          ? `<button class="btn-secondary" id="panelSignOutBtn">Sign Out</button>`
          : `<button class="btn-primary" id="panelSignInBtn">Sign In with Google</button>`}
      </div>
      <div class="glass-panel">
        <h3>Appearance &amp; Bridge</h3>
        <p>Adaptive Samsung One UI Blue theme (Current: <strong>${state.themeMode.toUpperCase()}</strong>) and DMXplay+ Local Server Bridge settings.</p>
        <div class="detail-actions">
          <button class="btn-primary" id="panelCycleThemeBtn">Switch Theme</button>
          <button class="btn-secondary" id="panelOpenBridgeBtn">Configure Bridge</button>
        </div>
      </div>
      ${tab === 'settings' ? `
      <div class="glass-panel">
        <h3>Android Companion App</h3>
        <p>Unlock offline Lark &amp; Visha Media Player, Spotify-style Live Lyrics with Gemini AI generation, WhatsApp Status Saver, MP3 Converter &amp; Biometric Vault.</p>
        <a href="https://github.com/DonMcKendiez/AnyFilm/releases/latest" target="_blank" rel="noopener noreferrer" class="btn-primary">Download APK v4.8</a>
      </div>` : ''}
    </div>`;

  document.getElementById('panelSignInBtn')?.addEventListener('click', handleSignIn);
  document.getElementById('panelSignOutBtn')?.addEventListener('click', () => signOut(auth).catch(() => {}));
  document.getElementById('panelCycleThemeBtn')?.addEventListener('click', () => {
    const order = ['auto', 'light', 'dark'];
    const next = order[(order.indexOf(state.themeMode) + 1) % order.length];
    applyThemeMode(next, true);
    renderProfileOrSettings(tab);
  });
  document.getElementById('panelOpenBridgeBtn')?.addEventListener('click', () => el.bridgeSettingsBtn.click());
}

async function performSearch(query) {
  const q = query.trim();
  if (!q) {
    loadTabCatalog('home');
    return;
  }
  el.heroSection.classList.add('hidden');
  el.contextualFilters.classList.add('hidden');
  el.statusBanner.classList.remove('hidden');
  el.statusBannerTitle.textContent = `Search Results for "${q}"`;
  el.statusBannerSubtitle.textContent = state.bridgeConnected ? 'Searching live DMXplay+ index...' : 'Searching live catalog...';
  el.catalogContainer.innerHTML = waveformLoaderHtml('Searching titles & actors...');

  try {
    let items = [];
    let actors = [];
    if (state.bridgeConnected) {
      const data = await fetchBridgeJson(`/search?q=${encodeURIComponent(q)}&page=1`);
      items = (data?.data?.items || data?.data?.list || []).map((i) => normalizeBridgeItem(i)).filter(Boolean);
    }
    if (!items.length) {
      const data = await fetchTmdbJson('search/multi', `query=${encodeURIComponent(q)}&page=1`);
      items = (data.results || []).filter((r) => r.media_type === 'movie' || r.media_type === 'tv').map((r) => normalizeTmdbItem(r)).filter(Boolean);
      actors = (data.results || [])
        .filter((r) => r.media_type === 'person' && r.profile_path)
        .slice(0, 8)
        .map((p) => ({
          personId: p.id,
          name: p.name,
          knownFor: p.known_for_department || 'Acting',
          profileUrl: `${TMDB_IMG}w185${p.profile_path}`
        }));
    }
    el.statusBannerSubtitle.textContent = `${items.length} matching titles found`;
    if (actors.length) state.popularActors = actors;
    renderSections(items.length ? [{ title: 'Matching Titles', items }] : [], true, actors.length > 0);
  } catch (_) {
    el.statusBannerSubtitle.textContent = 'Search error — please retry';
    renderSections([], true, false);
  }
}

// Detail Modal
async function openDetailModal(item) {
  state.currentDetail = { ...item };
  state.selectedResourceId = null;
  state.selectedSeason = 1;
  state.currentSeasons = [];

  el.detailModal.classList.remove('hidden');
  el.detailBackdropImg.src = item.backdrop || item.poster || FALLBACK_POSTER;
  el.detailPosterImg.src = item.poster || FALLBACK_POSTER;
  el.detailTitle.textContent = item.name;
  el.detailOverview.textContent = item.description || 'Loading synopsis...';
  el.detailSourcesBlock.classList.add('hidden');
  el.detailEpisodesBlock.classList.add('hidden');
  el.detailCastBlock.classList.add('hidden');
  updateDetailBadges(item);
  updateWatchlistButtons();

  const sid = stripProviderPrefix(item.subjectId);
  if (state.bridgeConnected && item.provider !== 'tmdb') {
    try {
      const detailResp = await fetchBridgeJson(`/detail/${encodeURIComponent(sid)}`);
      const d = detailResp?.data;
      if (d) {
        state.currentDetail.description = d.description || item.description;
        state.currentDetail.isTvShow = Boolean(item.isTvShow || Number(d.subjectType) === 2 || Number(d.subjectType) === 3 || Number(d.subjectType) === 5);
        el.detailOverview.textContent = state.currentDetail.description || 'Stream now on DMXplay+ Web.';
        updateDetailBadges({ ...state.currentDetail, genres: d.genres || item.genres });
        renderDetectors(d.resourceDetectors || []);
        renderCast(d.cast || []);
      }
      if (state.currentDetail.isTvShow) {
        const epResp = await fetchBridgeJson(`/episodes/${encodeURIComponent(sid)}`);
        state.currentSeasons = epResp?.data?.seasons || [];
        renderSeasonsAndEpisodes();
      }
    } catch (_) {}
  } else {
    try {
      const endpoint = item.isTvShow ? `tv/${sid}` : `movie/${sid}`;
      const tmdbDetail = await fetchTmdbJson(endpoint, 'append_to_response=videos,credits');
      state.currentDetail.description = tmdbDetail.overview || item.description;
      state.currentDetail.youtubeKey = (tmdbDetail.videos?.results || []).find((v) => v.site === 'YouTube' && (v.type === 'Trailer' || v.type === 'Teaser'))?.key || '';
      el.detailOverview.textContent = state.currentDetail.description || 'No description available.';
      const genres = (tmdbDetail.genres || []).map((g) => g.name);
      updateDetailBadges({ ...state.currentDetail, genres });

      const cast = (tmdbDetail.credits?.cast || []).slice(0, 14).map((c) => ({
        personId: c.id,
        name: c.name,
        role: c.character || 'Cast',
        avatar: c.profile_path ? `${TMDB_IMG}w185${c.profile_path}` : FALLBACK_POSTER
      }));
      renderCast(cast);

      if (item.isTvShow && Array.isArray(tmdbDetail.seasons)) {
        state.currentSeasons = tmdbDetail.seasons
          .filter((s) => s.season_number > 0)
          .map((s) => ({
            seasonNumber: s.season_number,
            episodes: Array.from({ length: Math.min(50, s.episode_count || 1) }, (_, idx) => ({
              episodeNumber: idx + 1,
              title: `Episode ${idx + 1}`
            }))
          }));
        renderSeasonsAndEpisodes();
      }
    } catch (_) {}
  }
}

function updateDetailBadges(item) {
  const badges = [];
  if (item.rating) badges.push(`★ ${item.rating}`);
  if (item.year) badges.push(item.year);
  badges.push(item.isTvShow ? 'Series' : 'Movie');
  if (Array.isArray(item.genres)) item.genres.slice(0, 3).forEach((g) => badges.push(g));
  el.detailBadges.innerHTML = badges.map((b) => `<span class="detail-badge">${b}</span>`).join('');
}

function renderDetectors(detectors) {
  if (!detectors.length) return;
  el.detailSourcesBlock.classList.remove('hidden');
  el.detailSourcesList.innerHTML = '';
  detectors.forEach((det, idx) => {
    const btn = document.createElement('button');
    btn.className = `pill-btn${idx === 0 ? ' active' : ''}`;
    btn.textContent = det.name || `Source ${idx + 1}`;
    if (idx === 0) state.selectedResourceId = det.resourceId;
    btn.addEventListener('click', () => {
      state.selectedResourceId = det.resourceId;
      el.detailSourcesList.querySelectorAll('.pill-btn').forEach((p) => p.classList.remove('active'));
      btn.classList.add('active');
    });
    el.detailSourcesList.appendChild(btn);
  });
}

function renderSeasonsAndEpisodes() {
  if (!state.currentSeasons.length) return;
  el.detailEpisodesBlock.classList.remove('hidden');
  el.detailSeasonsList.innerHTML = '';
  state.currentSeasons.forEach((s, idx) => {
    const sNum = Number(s.seasonNumber || idx + 1);
    const btn = document.createElement('button');
    btn.className = `pill-btn${idx === 0 ? ' active' : ''}`;
    btn.textContent = `Season ${sNum}`;
    if (idx === 0) state.selectedSeason = sNum;
    btn.addEventListener('click', () => {
      state.selectedSeason = sNum;
      el.detailSeasonsList.querySelectorAll('.pill-btn').forEach((p) => p.classList.remove('active'));
      btn.classList.add('active');
      renderEpisodeGrid(s.episodes || []);
    });
    el.detailSeasonsList.appendChild(btn);
  });
  renderEpisodeGrid(state.currentSeasons[0].episodes || []);
}

function renderEpisodeGrid(episodes) {
  el.detailEpisodesGrid.innerHTML = '';
  episodes.forEach((ep) => {
    const epNum = Number(ep.episodeNumber || 1);
    const btn = document.createElement('button');
    btn.className = 'episode-btn';
    btn.innerHTML = `<strong>Episode ${epNum}</strong><span>${ep.title || `Episode ${epNum}`}</span>`;
    btn.addEventListener('click', () => openPlayer(state.currentDetail, state.selectedSeason, epNum, 0));
    el.detailEpisodesGrid.appendChild(btn);
  });
}

function renderCast(cast) {
  if (!cast.length) return;
  el.detailCastBlock.classList.remove('hidden');
  el.detailCastRail.innerHTML = '';
  cast.forEach((c) => {
    const card = document.createElement('button');
    card.className = 'cast-card';
    card.innerHTML = `
      <img src="${c.avatar || FALLBACK_POSTER}" alt="${c.name}" loading="lazy" onerror="this.src='${FALLBACK_POSTER}'" />
      <strong>${c.name}</strong>
      <span>${c.role || ''}</span>`;
    card.addEventListener('click', () => openActorModal(c.name, c.personId || null, c.avatar));
    el.detailCastRail.appendChild(card);
  });
}

// About Actor & Movies by Actor Modal
async function openActorModal(name, personId = null, avatarHint = FALLBACK_POSTER) {
  el.actorModal.classList.remove('hidden');
  el.actorNameTitle.textContent = name;
  el.actorKnownForBadge.textContent = 'Actor Profile';
  el.actorFacts.textContent = 'Fetching biography & filmography...';
  el.actorBioText.textContent = 'Loading...';
  el.actorPortraitImg.src = avatarHint || FALLBACK_POSTER;
  el.actorPhotosBlock.classList.add('hidden');
  el.actorCreditsGrid.innerHTML = waveformLoaderHtml('Loading filmography...');
  state.actorFilterType = 'all';
  state.actorSort = 'popular';

  try {
    let pid = personId;
    if (!pid) {
      const sr = await fetchTmdbJson('search/person', `query=${encodeURIComponent(name)}&page=1`);
      pid = sr.results?.[0]?.id;
    }
    if (!pid) throw new Error('Actor profile not found');

    const details = await fetchTmdbJson(`person/${pid}`, 'append_to_response=combined_credits,images');
    el.actorNameTitle.textContent = details.name || name;
    el.actorKnownForBadge.textContent = details.known_for_department || 'Acting';
    el.actorPortraitImg.src = details.profile_path ? `${TMDB_IMG}w300${details.profile_path}` : (avatarHint || FALLBACK_POSTER);

    const facts = [];
    if (details.birthday) facts.push(`Born ${details.birthday}`);
    if (details.place_of_birth) facts.push(details.place_of_birth);
    el.actorFacts.textContent = facts.join(' • ') || 'Featured Cinema Artist';
    el.actorBioText.textContent = details.biography?.trim() || `${details.name || name} is a featured performer with titles across movies and series.`;

    const photos = (details.images?.profiles || []).slice(0, 10).map((p) => `${TMDB_IMG}w185${p.file_path}`);
    if (photos.length) {
      el.actorPhotosBlock.classList.remove('hidden');
      el.actorPhotosRail.innerHTML = photos.map((src) => `<img src="${src}" alt="${details.name}" loading="lazy" />`).join('');
    }

    const castRaw = details.combined_credits?.cast || [];
    const seen = new Set();
    const credits = [];
    for (const c of castRaw) {
      if (!c.id || !c.poster_path) continue;
      if (c.media_type !== 'movie' && c.media_type !== 'tv') continue;
      const key = `${c.media_type}_${c.id}`;
      if (seen.has(key)) continue;
      seen.add(key);
      const item = normalizeTmdbItem(c);
      if (item) credits.push(item);
    }

    state.currentActorProfile = { name: details.name || name, credits };
    el.actorCreditsHeading.textContent = `Known For & Credits (${credits.length})`;
    renderActorCredits();
  } catch (err) {
    el.actorFacts.textContent = 'Unavailable';
    el.actorBioText.textContent = 'Could not load biography for this actor right now.';
    el.actorCreditsGrid.innerHTML = '<div class="empty-state">No filmography found.</div>';
  }
}

function renderActorCredits() {
  const profile = state.currentActorProfile;
  if (!profile) return;

  el.actorTypeFilterRow.querySelectorAll('.pill-btn').forEach((b) => b.classList.toggle('active', b.dataset.actorType === state.actorFilterType));
  el.actorSortRow.querySelectorAll('.pill-btn').forEach((b) => b.classList.toggle('active', b.dataset.actorSort === state.actorSort));

  let list = profile.credits.filter((c) => {
    if (state.actorFilterType === 'movie') return !c.isTvShow;
    if (state.actorFilterType === 'tv') return c.isTvShow;
    return true;
  });

  if (state.actorSort === 'newest') {
    list = [...list].sort((a, b) => Number(b.year || 0) - Number(a.year || 0));
  } else if (state.actorSort === 'rating') {
    list = [...list].sort((a, b) => Number(b.rating || 0) - Number(a.rating || 0));
  } else {
    list = [...list].sort((a, b) => (b.popularity || 0) - (a.popularity || 0));
  }

  el.actorCreditsGrid.innerHTML = '';
  if (!list.length) {
    el.actorCreditsGrid.innerHTML = '<div class="empty-state">No matching titles for this filter.</div>';
    return;
  }

  list.slice(0, 60).forEach((credit) => {
    const card = createMediaCard(credit);
    card.addEventListener('click', () => {
      el.actorModal.classList.add('hidden');
    }, { capture: true });
    el.actorCreditsGrid.appendChild(card);
  });
}

// Player Engine
function destroyPlayer() {
  if (state.hlsInstance) {
    state.hlsInstance.destroy();
    state.hlsInstance = null;
  }
  el.videoPlayer.pause();
  el.videoPlayer.removeAttribute('src');
  el.videoPlayer.querySelectorAll('track').forEach((t) => t.remove());
  el.videoPlayer.load();
  el.youtubePlayer.src = '';
  el.youtubePlayer.classList.add('hidden');
  el.playerFallback.classList.add('hidden');
  el.playerLoader.classList.add('hidden');
  el.videoPlayer.classList.remove('hidden');
}

function buildProxiedMediaUrl(rawUrl, cookie = '') {
  if (!rawUrl) return '';
  if (state.bridgeUrl && state.bridgeConnected) {
    const c = cookie ? `&cookie=${encodeURIComponent(cookie)}` : '';
    return `${state.bridgeUrl}/cast-proxy?url=${encodeURIComponent(rawUrl)}${c}`;
  }
  return rawUrl;
}

async function openPlayer(item, season = 1, episode = 1, resumeMs = 0) {
  if (!item) return;
  el.detailModal.classList.add('hidden');
  el.actorModal.classList.add('hidden');
  el.playerModal.classList.remove('hidden');
  destroyPlayer();
  el.playerLoader.classList.remove('hidden');

  state.playerItem = item;
  state.playerSeason = season;
  state.playerEpisode = episode;
  el.playerTitle.textContent = item.name;
  el.playerSubtitleMeta.textContent = item.isTvShow ? `Season ${season} • Episode ${episode}` : 'Feature Film';
  el.playerSyncStatus.textContent = state.currentUser ? 'Cloud Sync Active' : 'Guest Mode (Sign in to sync)';
  el.qualitySelect.innerHTML = '<option value="">Quality: Auto</option>';
  el.subtitleSelect.innerHTML = '<option value="">Subtitles: Off</option>';

  const sid = stripProviderPrefix(item.subjectId);

  if (state.bridgeConnected && item.provider !== 'tmdb') {
    try {
      const resParam = state.selectedResourceId ? `&resource_id=${encodeURIComponent(state.selectedResourceId)}` : '';
      const streamData = await fetchBridgeJson(
        `/stream/${encodeURIComponent(sid)}?season=${season}&episode=${episode}&quality=Auto${resParam}`
      );
      const streamList = Array.isArray(streamData.streamList) ? streamData.streamList : [];
      const subtitles = Array.isArray(streamData.subtitles) ? streamData.subtitles : [];
      const primaryUrl = streamData.url || streamList[0]?.url || '';
      const primaryCookie = streamData.cookie || streamList[0]?.cookie || '';

      if (streamList.length) {
        el.qualitySelect.innerHTML = streamList.map((s, idx) =>
          `<option value="${idx}" data-url="${encodeURIComponent(s.url || '')}" data-cookie="${encodeURIComponent(s.cookie || primaryCookie)}">${s.quality || 'Auto'}</option>`
        ).join('');
      }
      if (subtitles.length) {
        el.subtitleSelect.innerHTML = '<option value="">Subtitles: Off</option>' + subtitles.map((sub, idx) =>
          `<option value="${idx}" data-url="${encodeURIComponent(sub.url || '')}">${sub.lanName || sub.lan || 'Subtitle'}</option>`
        ).join('');
      }

      if (primaryUrl) {
        loadVideoSource(buildProxiedMediaUrl(primaryUrl, primaryCookie), resumeMs);
        return;
      }
    } catch (_) {}
  }

  el.playerLoader.classList.add('hidden');
  if (item.youtubeKey) {
    el.videoPlayer.classList.add('hidden');
    el.youtubePlayer.classList.remove('hidden');
    el.youtubePlayer.src = `https://www.youtube.com/embed/${item.youtubeKey}?autoplay=1&rel=0`;
    el.playerSubtitleMeta.textContent += ' • Official Trailer (Connect DMXplay+ Bridge for full stream)';
    return;
  }

  el.videoPlayer.classList.add('hidden');
  el.playerFallback.classList.remove('hidden');
}

function loadVideoSource(srcUrl, resumeMs = 0) {
  el.playerLoader.classList.add('hidden');
  el.playerFallback.classList.add('hidden');
  el.youtubePlayer.classList.add('hidden');
  el.videoPlayer.classList.remove('hidden');

  if (state.hlsInstance) {
    state.hlsInstance.destroy();
    state.hlsInstance = null;
  }

  const startAtSec = resumeMs > 3000 ? Math.floor(resumeMs / 1000) : 0;
  const isHls = srcUrl.includes('.m3u8');

  if (isHls && window.Hls && window.Hls.isSupported()) {
    const hls = new window.Hls({ enableWorker: true });
    hls.loadSource(srcUrl);
    hls.attachMedia(el.videoPlayer);
    hls.on(window.Hls.Events.MANIFEST_PARSED, () => {
      if (startAtSec > 0) el.videoPlayer.currentTime = startAtSec;
      el.videoPlayer.play().catch(() => {});
    });
    state.hlsInstance = hls;
  } else {
    el.videoPlayer.src = srcUrl;
    el.videoPlayer.onloadedmetadata = () => {
      if (startAtSec > 0) el.videoPlayer.currentTime = startAtSec;
      el.videoPlayer.play().catch(() => {});
    };
  }
}

// Event Bindings
el.themeToggleBtn?.addEventListener('click', () => {
  const order = ['auto', 'light', 'dark'];
  const next = order[(order.indexOf(state.themeMode) + 1) % order.length];
  applyThemeMode(next, true);
  showToast(`One UI Theme: ${next.charAt(0).toUpperCase() + next.slice(1)}`);
});

el.videoPlayer.addEventListener('timeupdate', () => {
  const now = Date.now();
  if (!state.playerItem || el.videoPlayer.paused || now - state.lastHistorySyncMs < 5000) return;
  state.lastHistorySyncMs = now;
  const seeMs = Math.floor((el.videoPlayer.currentTime || 0) * 1000);
  const totalMs = Math.floor((el.videoPlayer.duration || 0) * 1000);
  saveWatchHistory(state.playerItem, state.playerSeason, state.playerEpisode, seeMs, totalMs);
});

el.videoPlayer.addEventListener('pause', () => {
  if (!state.playerItem || !el.videoPlayer.currentTime) return;
  const seeMs = Math.floor(el.videoPlayer.currentTime * 1000);
  const totalMs = Math.floor((el.videoPlayer.duration || 0) * 1000);
  saveWatchHistory(state.playerItem, state.playerSeason, state.playerEpisode, seeMs, totalMs);
});

el.qualitySelect.addEventListener('change', () => {
  const opt = el.qualitySelect.selectedOptions[0];
  const rawUrl = opt?.dataset?.url ? decodeURIComponent(opt.dataset.url) : '';
  const cookie = opt?.dataset?.cookie ? decodeURIComponent(opt.dataset.cookie) : '';
  if (rawUrl) {
    const curMs = Math.floor((el.videoPlayer.currentTime || 0) * 1000);
    loadVideoSource(buildProxiedMediaUrl(rawUrl, cookie), curMs);
  }
});

el.subtitleSelect.addEventListener('change', async () => {
  el.videoPlayer.querySelectorAll('track').forEach((t) => {
    if (t.dataset.blobUrl) URL.revokeObjectURL(t.dataset.blobUrl);
    t.remove();
  });
  const opt = el.subtitleSelect.selectedOptions[0];
  const rawUrl = opt?.dataset?.url ? decodeURIComponent(opt.dataset.url) : '';
  if (!rawUrl) return;
  let trackSrc = buildProxiedMediaUrl(rawUrl, '');
  let blobUrl = '';
  try {
    const resp = await fetch(trackSrc);
    if (resp.ok) {
      const text = await resp.text();
      const vttText = text.trimStart().startsWith('WEBVTT')
        ? text
        : 'WEBVTT\n\n' + text.replace(/\r\n/g, '\n').replace(/(\d{2}:\d{2}:\d{2}),(\d{3})/g, '$1.$2');
      blobUrl = URL.createObjectURL(new Blob([vttText], { type: 'text/vtt' }));
      trackSrc = blobUrl;
    }
  } catch (_) {}
  const track = document.createElement('track');
  track.kind = 'subtitles';
  track.label = opt.textContent || 'Subtitles';
  track.default = true;
  track.src = trackSrc;
  if (blobUrl) track.dataset.blobUrl = blobUrl;
  el.videoPlayer.appendChild(track);
  if (el.videoPlayer.textTracks[0]) el.videoPlayer.textTracks[0].mode = 'showing';
});

document.querySelectorAll('.sidebar-link, .mobile-nav-btn').forEach((btn) => {
  btn.addEventListener('click', () => loadTabCatalog(btn.dataset.tab));
});

el.typeFilterSelect?.addEventListener('change', (e) => {
  const val = e.target.value;
  loadTabCatalog(val === 'all' ? 'home' : val);
});

document.querySelector('[data-jump="history"]')?.addEventListener('click', () => loadTabCatalog('history'));
document.querySelector('.sidebar-see-all')?.addEventListener('click', () => loadTabCatalog('history'));
[el.brandHomeBtn, el.mobileBrandBtn].forEach((b) => {
  b?.addEventListener('click', (e) => {
    e.preventDefault();
    loadTabCatalog('home');
  });
});

el.resetViewBtn.addEventListener('click', () => {
  el.searchInput.value = '';
  el.clearSearchBtn.classList.add('hidden');
  loadTabCatalog('home');
});

el.searchForm.addEventListener('submit', (e) => {
  e.preventDefault();
  performSearch(el.searchInput.value);
});
el.searchInput.addEventListener('input', () => {
  el.clearSearchBtn.classList.toggle('hidden', !el.searchInput.value);
});
el.clearSearchBtn.addEventListener('click', () => {
  el.searchInput.value = '';
  el.clearSearchBtn.classList.add('hidden');
  loadTabCatalog('home');
});

el.heroWatchBtn.addEventListener('click', () => state.heroItem && openDetailModal(state.heroItem));
el.heroWatchlistBtn.addEventListener('click', () => state.heroItem && toggleWatchlistItem(state.heroItem));
el.detailWatchlistBtn.addEventListener('click', () => state.currentDetail && toggleWatchlistItem(state.currentDetail));
el.detailPlayBtn.addEventListener('click', () => state.currentDetail && openPlayer(state.currentDetail, state.selectedSeason || 1, 1, 0));

el.closeDetailBtn.addEventListener('click', () => el.detailModal.classList.add('hidden'));
el.detailModal.addEventListener('click', (e) => { if (e.target === el.detailModal) el.detailModal.classList.add('hidden'); });

el.closeActorBtn.addEventListener('click', () => el.actorModal.classList.add('hidden'));
el.actorModal.addEventListener('click', (e) => { if (e.target === el.actorModal) el.actorModal.classList.add('hidden'); });
el.actorTypeFilterRow.querySelectorAll('[data-actor-type]').forEach((b) => {
  b.addEventListener('click', () => {
    state.actorFilterType = b.dataset.actorType;
    renderActorCredits();
  });
});
el.actorSortRow.querySelectorAll('[data-actor-sort]').forEach((b) => {
  b.addEventListener('click', () => {
    state.actorSort = b.dataset.actorSort;
    renderActorCredits();
  });
});

el.closePlayerBtn.addEventListener('click', () => {
  destroyPlayer();
  el.playerModal.classList.add('hidden');
});

el.playCustomStreamBtn.addEventListener('click', () => {
  const url = el.customStreamInput.value.trim();
  if (!url) return showToast('Enter a valid .m3u8 or .mp4 URL');
  loadVideoSource(buildProxiedMediaUrl(url, ''), 0);
});

el.bridgeSettingsBtn.addEventListener('click', () => {
  el.bridgeUrlInput.value = state.bridgeUrl || 'http://127.0.0.1:3000';
  el.bridgeTestResult.textContent = '';
  el.bridgeModal.classList.remove('hidden');
});
el.openBridgeFromPlayerBtn.addEventListener('click', () => {
  el.bridgeUrlInput.value = state.bridgeUrl || 'http://127.0.0.1:3000';
  el.bridgeModal.classList.remove('hidden');
});
el.closeBridgeModalBtn.addEventListener('click', () => el.bridgeModal.classList.add('hidden'));

el.saveBridgeBtn.addEventListener('click', async () => {
  const candidate = el.bridgeUrlInput.value.trim().replace(/\/+$/, '');
  if (!candidate) return;
  el.bridgeTestResult.textContent = 'Testing connection...';
  state.bridgeUrl = candidate;
  const ok = await detectBridge();
  if (ok) {
    localStorage.setItem('dmxplay_bridge_url', candidate);
    el.bridgeTestResult.textContent = '✓ Connected to DMXplay+ Bridge!';
    el.bridgeTestResult.style.color = '#22c55e';
    setTimeout(() => {
      el.bridgeModal.classList.add('hidden');
      loadTabCatalog('home');
    }, 650);
  } else {
    el.bridgeTestResult.textContent = '✕ Could not reach DMXplay+ Bridge at this address.';
    el.bridgeTestResult.style.color = '#ef4444';
  }
});

el.useWebCatalogBtn.addEventListener('click', () => {
  localStorage.removeItem('dmxplay_bridge_url');
  localStorage.removeItem('anyfilm_bridge_url');
  state.bridgeUrl = '';
  state.bridgeConnected = false;
  updateBridgeIndicator();
  el.bridgeModal.classList.add('hidden');
  loadTabCatalog('home');
});

// Boot Sequence
(async function init() {
  if (hasNativeBridge) {
    hydrateFromNativeBridge();
  } else {
    getRedirectResult(auth).catch(() => {});
    onAuthStateChanged(auth, (user) => {
      state.currentUser = user;
      if (user) {
        attachFirestoreListeners(user);
      } else {
        detachFirestoreListeners();
        state.cloudProfile = null;
        state.watchlist = [];
        state.history = [];
        refreshSyncViews();
      }
      renderAuthArea();
    });
  }

  renderAuthArea();
  renderSidebarContinue();
  await detectBridge();
  await loadTabCatalog('home');
})();
