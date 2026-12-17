package org.firstinspires.ftc.teamcode;

import com.acmerobotics.dashboard.FtcDashboard;
import com.acmerobotics.dashboard.config.Config;
import com.acmerobotics.dashboard.telemetry.MultipleTelemetry;
import com.qualcomm.hardware.lynx.LynxModule;
import com.qualcomm.robotcore.eventloop.opmode.LinearOpMode;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;
import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.util.ElapsedTime;
import com.qualcomm.robotcore.util.Range;

import java.util.Locale;

@Config
@TeleOp(name = "Main Drive", group = "TeleOp")
public class HumanDrivenOpMode extends LinearOpMode {

    // Launcher PIDF constants & speed presets
    public static double LAUNCHER_P = 0.0025;
    public static double LAUNCHER_I = 0.0001;
    public static double LAUNCHER_D = 0.00005;
    public static double LAUNCHER_F = 0.00040;

    public static double SPEED_LOW = 1500.0;
    public static double SPEED_HIGH = 3000.0;

    // Intake Lift Servo Constants
    public static double LIFT_SERVO_SPEED = 2.0;
    public static double LIFT_DEFAULT_START_POSITION = 0.075;
    public static double LIFT_MIN_POSITION = 0.075;
    public static double LIFT_MAX_POSITION = 1.0;
    public static boolean REVERSE_RIGHT_LIFT_SERVO = true;
    public static boolean INVERT_LIFT_DIRECTION = true;

    // Hardware components
    private DcMotor leftDrive;
    private DcMotor rightDrive;
    private DcMotor intake;
    private DcMotorEx launcher;
    private Servo intakeLiftLeft;
    private Servo intakeLiftRight;

    // States & Control Variables
    private boolean intakeOn = false;
    private double targetVelocity = 0.0;
    private double currentVelocity = 0.0;
    private double liftPosition;

    // Edge detection for buttons
    private boolean lastCross = false;
    private boolean lastDpadUp = false;
    private boolean lastDpadDown = false;

    // Timers
    private double integralError = 0.0;
    private double lastError = 0.0;
    private final ElapsedTime pidTimer = new ElapsedTime();
    private final ElapsedTime liftTimer = new ElapsedTime();

    @Override
    public void runOpMode() {
        telemetry = new MultipleTelemetry(telemetry, FtcDashboard.getInstance().getTelemetry());

        initHardware();

        telemetry.addData("Status", "Initialized - Press Start");
        telemetry.addData("Lift Position", String.format(Locale.US, "%.3f", liftPosition));
        telemetry.addData("Controls", "Gamepad1 LS = Drive | Cross = Intake | LB/RB = Drop/Lift Intake | DPad Up/Down = Launcher Speed");
        telemetry.update();

        waitForStart();
        pidTimer.reset();
        liftTimer.reset();

        if (isStopRequested()) {
            return;
        }

        // Hold initial position command immediately upon start
        intakeLiftLeft.setPosition(liftPosition);
        intakeLiftRight.setPosition(liftPosition);

        while (opModeIsActive()) {
            handleDriving();
            handleIntake();
            handleIntakeLift();
            handleLauncherSpeed();
            updateLauncherPID();
            updateTelemetry();
        }

        stopRobot();
    }

    private void initHardware() {
        for (LynxModule module : hardwareMap.getAll(LynxModule.class)) {
            module.setBulkCachingMode(LynxModule.BulkCachingMode.AUTO);
        }

        leftDrive = hardwareMap.get(DcMotor.class, "left");
        rightDrive = hardwareMap.get(DcMotor.class, "right");
        intake = hardwareMap.get(DcMotor.class, "intake");
        launcher = hardwareMap.get(DcMotorEx.class, "launcher");

        intakeLiftLeft = hardwareMap.get(Servo.class, "IntakeLiftLeft");
        intakeLiftRight = hardwareMap.get(Servo.class, "IntakeLiftRight");

        rightDrive.setDirection(DcMotor.Direction.REVERSE);
        launcher.setDirection(DcMotor.Direction.REVERSE);
        launcher.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.FLOAT);
        launcher.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);

        leftDrive.setPower(0);
        rightDrive.setPower(0);
        intake.setPower(0);
        launcher.setPower(0);

        initIntakeLift();
    }

    private void initIntakeLift() {
        updateLiftServoDirections();

        double initialLeft = intakeLiftLeft.getPosition();
        double initialRight = intakeLiftRight.getPosition();

        boolean leftValid = isValidPosition(initialLeft);
        boolean rightValid = isValidPosition(initialRight);

        if (leftValid) {
            liftPosition = initialLeft;
        } else if (rightValid) {
            liftPosition = initialRight;
        } else {
            liftPosition = LIFT_DEFAULT_START_POSITION;
        }

        liftPosition = Range.clip(liftPosition, LIFT_MIN_POSITION, LIFT_MAX_POSITION);

        intakeLiftLeft.setPosition(liftPosition);
        intakeLiftRight.setPosition(liftPosition);
    }

    private void handleDriving() {
        double drive = gamepad1.left_stick_y;
        double turn = -gamepad1.left_stick_x;
        leftDrive.setPower(drive + turn);
        rightDrive.setPower(drive - turn);
    }

    private void handleIntake() {
        if (gamepad1.cross && !lastCross) {
            intakeOn = !intakeOn;
        }
        lastCross = gamepad1.cross;

        intake.setPower(intakeOn ? -0.55 : 0.0);
    }

    private void handleIntakeLift() {
        double elapsedSeconds = liftTimer.seconds();
        liftTimer.reset();
        double dt = (elapsedSeconds <= 0.0 || elapsedSeconds > 0.1) ? 0.02 : elapsedSeconds;

        boolean dropPressed = gamepad1.left_bumper;
        boolean liftPressed = gamepad1.right_bumper;

        double oldPosition = liftPosition;

        if (liftPressed && !dropPressed) {
            liftPosition += Math.abs(LIFT_SERVO_SPEED) * dt;
        } else if (dropPressed && !liftPressed) {
            liftPosition -= Math.abs(LIFT_SERVO_SPEED) * dt;
        }

        liftPosition = Range.clip(liftPosition, LIFT_MIN_POSITION, LIFT_MAX_POSITION);

        if (liftPosition != oldPosition) {
            intakeLiftLeft.setPosition(liftPosition);
            intakeLiftRight.setPosition(liftPosition);
        }
    }

    private void handleLauncherSpeed() {
        if (gamepad1.dpad_up && !lastDpadUp) {
            if (targetVelocity == 0.0) {
                targetVelocity = SPEED_LOW;
            } else if (targetVelocity == SPEED_LOW) {
                targetVelocity = SPEED_HIGH;
            }
        }
        lastDpadUp = gamepad1.dpad_up;

        if (gamepad1.dpad_down && !lastDpadDown) {
            if (targetVelocity == SPEED_HIGH) {
                targetVelocity = SPEED_LOW;
            } else if (targetVelocity == SPEED_LOW) {
                targetVelocity = 0.0;
            }
        }
        lastDpadDown = gamepad1.dpad_down;
    }

    private void updateLauncherPID() {
        if (targetVelocity == 0.0) {
            if (launcher.getPower() != 0.0) {
                launcher.setPower(0.0);
            }
            currentVelocity = 0.0;
            integralError = 0.0;
            lastError = 0.0;
            pidTimer.reset();
            return;
        }

        double elapsedSeconds = pidTimer.seconds();
        pidTimer.reset();
        double dt = (elapsedSeconds <= 0.0 || elapsedSeconds > 0.1) ? 0.02 : elapsedSeconds;

        currentVelocity = launcher.getVelocity();
        double error = targetVelocity - currentVelocity;

        integralError = Range.clip(integralError + error * dt, -500.0, 500.0);
        double derivative = (error - lastError) / dt;
        lastError = error;

        double power = (targetVelocity * LAUNCHER_F)
                + (error * LAUNCHER_P)
                + (integralError * LAUNCHER_I)
                + (derivative * LAUNCHER_D);

        launcher.setPower(Range.clip(power, -1.0, 1.0));
    }

    private void updateLiftServoDirections() {
        Servo.Direction leftDir = INVERT_LIFT_DIRECTION ? Servo.Direction.REVERSE : Servo.Direction.FORWARD;
        Servo.Direction rightDir = (REVERSE_RIGHT_LIFT_SERVO ^ INVERT_LIFT_DIRECTION) ? Servo.Direction.REVERSE : Servo.Direction.FORWARD;

        intakeLiftLeft.setDirection(leftDir);
        intakeLiftRight.setDirection(rightDir);
    }

    private boolean isValidPosition(double position) {
        return !Double.isNaN(position) && position >= 0.0 && position <= 1.0;
    }

    private void updateTelemetry() {
        telemetry.addData("Status", "Running...");
        telemetry.addData("Launcher Target Velocity", targetVelocity);
        telemetry.addData("Launcher Actual Velocity", currentVelocity);
        telemetry.addData("Launcher Power", launcher.getPower());
        telemetry.addData("Intake Motor Active", intakeOn);
        telemetry.addData("Intake Lift Pos", String.format(Locale.US, "%.3f", liftPosition));
        telemetry.addData("Lift Controls", "Gamepad1 LB = Drop | RB = Lift");
        telemetry.update();
    }

    private void stopRobot() {
        leftDrive.setPower(0);
        rightDrive.setPower(0);
        intake.setPower(0);
        launcher.setPower(0);
    }
}

