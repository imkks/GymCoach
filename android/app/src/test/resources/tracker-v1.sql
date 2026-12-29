-- Original GymCoach tracker Room v1, identity 5bb06f11ca55220b968a2cc1bf1ad548

CREATE TABLE IF NOT EXISTS gym_places (id TEXT NOT NULL,
    name TEXT NOT NULL,
    barWeightKg REAL NOT NULL,
    equipmentJson TEXT NOT NULL,
    platesJson TEXT NOT NULL,
    dumbbellsJson TEXT NOT NULL,
    isDefault INTEGER NOT NULL,
    PRIMARY KEY(id));

CREATE TABLE IF NOT EXISTS exercises (id TEXT NOT NULL,
    name TEXT NOT NULL,
    primaryMuscle TEXT NOT NULL,
    secondaryMusclesJson TEXT NOT NULL,
    equipment TEXT NOT NULL,
    isCompound INTEGER NOT NULL,
    isBodyweight INTEGER NOT NULL,
    isUnilateral INTEGER NOT NULL,
    isPairedDumbbell INTEGER NOT NULL,
    posePresetKey TEXT,
    defaultIncrementKg REAL NOT NULL,
    aliasesJson TEXT NOT NULL,
    isCustom INTEGER NOT NULL,
    isRemote INTEGER NOT NULL,
    instructionsJson TEXT NOT NULL,
    mediaPath TEXT,
    videoPath TEXT,
    stickyNote TEXT NOT NULL,
    isFavorite INTEGER NOT NULL,
    unitOverride TEXT,
    PRIMARY KEY(id));
CREATE INDEX IF NOT EXISTS index_exercises_primaryMuscle ON exercises (primaryMuscle);
CREATE INDEX IF NOT EXISTS index_exercises_equipment ON exercises (equipment);
CREATE INDEX IF NOT EXISTS index_exercises_isCustom ON exercises (isCustom);
CREATE INDEX IF NOT EXISTS index_exercises_isRemote ON exercises (isRemote);

CREATE TABLE IF NOT EXISTS exercise_aliases (normalizedAlias TEXT NOT NULL,
    exerciseId TEXT NOT NULL,
    source TEXT NOT NULL,
    PRIMARY KEY(normalizedAlias));
CREATE INDEX IF NOT EXISTS index_exercise_aliases_exerciseId ON exercise_aliases (exerciseId);

CREATE TABLE IF NOT EXISTS routines (id TEXT NOT NULL,
    name TEXT NOT NULL,
    splitTag TEXT NOT NULL,
    folderId TEXT,
    routineType TEXT NOT NULL,
    orderIndex INTEGER NOT NULL,
    PRIMARY KEY(id));
CREATE INDEX IF NOT EXISTS index_routines_orderIndex ON routines (orderIndex);

CREATE TABLE IF NOT EXISTS routine_slots (id TEXT NOT NULL,
    routineId TEXT NOT NULL,
    orderIndex INTEGER NOT NULL,
    exerciseId TEXT NOT NULL,
    targetSets INTEGER NOT NULL,
    targetRepMin INTEGER NOT NULL,
    targetRepMax INTEGER NOT NULL,
    targetRir REAL NOT NULL,
    restSeconds INTEGER NOT NULL,
    progressionPolicy TEXT NOT NULL,
    supersetGroupId TEXT,
    PRIMARY KEY(id),
    FOREIGN KEY(routineId) REFERENCES routines(id) ON UPDATE NO ACTION ON DELETE CASCADE );
CREATE INDEX IF NOT EXISTS index_routine_slots_routineId ON routine_slots (routineId);
CREATE INDEX IF NOT EXISTS index_routine_slots_exerciseId ON routine_slots (exerciseId);

CREATE TABLE IF NOT EXISTS workout_sessions (id TEXT NOT NULL,
    routineId TEXT,
    gymPlaceId TEXT NOT NULL,
    name TEXT NOT NULL,
    startedAtMs INTEGER NOT NULL,
    finishedAtMs INTEGER,
    bodyweightKg REAL NOT NULL,
    isDeload INTEGER NOT NULL,
    noProg INTEGER NOT NULL,
    sleepScore INTEGER,
    energyScore INTEGER,
    notes TEXT NOT NULL,
    isActive INTEGER NOT NULL,
    debriefJson TEXT,
    PRIMARY KEY(id));
CREATE INDEX IF NOT EXISTS index_workout_sessions_startedAtMs ON workout_sessions (startedAtMs);
CREATE INDEX IF NOT EXISTS index_workout_sessions_isActive ON workout_sessions (isActive);
CREATE INDEX IF NOT EXISTS index_workout_sessions_routineId ON workout_sessions (routineId);

CREATE TABLE IF NOT EXISTS workout_exercises (id TEXT NOT NULL,
    sessionId TEXT NOT NULL,
    exerciseId TEXT NOT NULL,
    orderIndex INTEGER NOT NULL,
    supersetGroupId TEXT,
    swappedFromExerciseId TEXT,
    routineSlotIndex INTEGER,
    isUnilateral INTEGER NOT NULL,
    isPairedDumbbell INTEGER NOT NULL,
    targetSets INTEGER NOT NULL,
    targetRepMin INTEGER NOT NULL,
    targetRepMax INTEGER NOT NULL,
    targetRir REAL NOT NULL,
    restSeconds INTEGER NOT NULL,
    progressionPolicy TEXT NOT NULL,
    notes TEXT NOT NULL,
    PRIMARY KEY(id),
    FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE );
CREATE INDEX IF NOT EXISTS index_workout_exercises_sessionId ON workout_exercises (sessionId);
CREATE INDEX IF NOT EXISTS index_workout_exercises_exerciseId ON workout_exercises (exerciseId);

CREATE TABLE IF NOT EXISTS workout_sets (id TEXT NOT NULL,
    workoutExerciseId TEXT NOT NULL,
    setIndex INTEGER NOT NULL,
    setType TEXT NOT NULL,
    weightKg REAL NOT NULL,
    reps INTEGER NOT NULL,
    leftReps INTEGER,
    rightReps INTEGER,
    warmupPct INTEGER,
    isBareBar INTEGER NOT NULL,
    rir REAL,
    rpe REAL,
    completed INTEGER NOT NULL,
    completedAtMs INTEGER,
    formAnalysisId INTEGER,
    linkedFormJson TEXT,
    prBadgesJson TEXT NOT NULL,
    PRIMARY KEY(id),
    FOREIGN KEY(workoutExerciseId) REFERENCES workout_exercises(id) ON UPDATE NO ACTION ON DELETE CASCADE );
CREATE INDEX IF NOT EXISTS index_workout_sets_workoutExerciseId ON workout_sets (workoutExerciseId);
CREATE INDEX IF NOT EXISTS index_workout_sets_formAnalysisId ON workout_sets (formAnalysisId);

CREATE TABLE IF NOT EXISTS form_analyses (id INTEGER NOT NULL,
    sourceLabel TEXT NOT NULL,
    exerciseKey TEXT NOT NULL,
    trainingStyle TEXT NOT NULL,
    analysisQuality TEXT NOT NULL,
    angleMode TEXT NOT NULL,
    setScore INTEGER,
    repCount INTEGER NOT NULL,
    velocityLossPct REAL,
    scoreTrendDelta INTEGER,
    topFix TEXT,
    reportJson TEXT NOT NULL,
    coachResponseJson TEXT,
    benchmarkJson TEXT NOT NULL,
    createdAtMs INTEGER NOT NULL,
    PRIMARY KEY(id));
CREATE INDEX IF NOT EXISTS index_form_analyses_createdAtMs ON form_analyses (createdAtMs);
CREATE INDEX IF NOT EXISTS index_form_analyses_exerciseKey ON form_analyses (exerciseKey);

CREATE TABLE IF NOT EXISTS body_profiles (id TEXT NOT NULL,
    heightCm REAL NOT NULL,
    neckCm REAL NOT NULL,
    torsoCm REAL NOT NULL,
    upperArmCm REAL NOT NULL,
    forearmCm REAL NOT NULL,
    thighCm REAL NOT NULL,
    shinCm REAL NOT NULL,
    shoulderWidthCm REAL NOT NULL,
    scanMethod TEXT NOT NULL,
    scannedAtMs INTEGER NOT NULL,
    PRIMARY KEY(id));

CREATE TABLE IF NOT EXISTS reference_templates (id TEXT NOT NULL,
    name TEXT NOT NULL,
    cameraView TEXT NOT NULL,
    primaryJoint TEXT NOT NULL,
    toleranceDeg REAL NOT NULL,
    templateJson TEXT NOT NULL,
    createdAtMs INTEGER NOT NULL,
    PRIMARY KEY(id));

CREATE TABLE IF NOT EXISTS body_weighins (id TEXT NOT NULL,
    recordedAtMs INTEGER NOT NULL,
    weightKg REAL NOT NULL,
    source TEXT NOT NULL,
    note TEXT NOT NULL,
    PRIMARY KEY(id));
CREATE INDEX IF NOT EXISTS index_body_weighins_recordedAtMs ON body_weighins (recordedAtMs);
