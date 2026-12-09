/**
 * @author Scott Michaels
 * Copyright (C) 2013 Thirty Meter Telescope Corporation. 
 * All Rights Reserved.
 */
package org.tmt.aps.peas.procedure.executor;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Future;

import jakarta.annotation.PostConstruct;
import jakarta.ejb.Asynchronous;
import jakarta.ejb.EJB;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;

import org.jboss.logging.Logger;
import org.tmt.aps.peas.Constants;
import org.tmt.aps.peas.common.FloatPoint;
import org.tmt.aps.peas.common.MessageGenerator;
import org.tmt.aps.peas.common.Utils;
import org.tmt.aps.peas.computation.business.ComputationLibraryImpl;
import org.tmt.aps.peas.computation.java.AutoRefMapCheckException;
import org.tmt.aps.peas.computation.model.CalcDesiredActDeltasRmsEomResult;
import org.tmt.aps.peas.computation.model.CalcM2ActuatorsFromPttResult;
import org.tmt.aps.peas.computation.model.CalcM2M1Result;
import org.tmt.aps.peas.computation.model.CalcM2PttErrorsMeanEomResult;
import org.tmt.aps.peas.computation.model.CalcSegmentMeanTipTiltsResult;
import org.tmt.aps.peas.computation.model.CentroidOffsetsResult;
import org.tmt.aps.peas.computation.model.DecomposeActsResult;
import org.tmt.aps.peas.computation.model.FindCentroidsResult;
import org.tmt.aps.peas.computation.model.M2FocusAndTilts;
import org.tmt.aps.peas.computation.model.StartupComputationsResult;
import org.tmt.aps.peas.computation.model.SubimageDefList;
import org.tmt.aps.peas.config.business.ConstantsCache;
import org.tmt.aps.peas.config.business.SubimageDefCache;
import org.tmt.aps.peas.config.model.CalcM2M1Config;
import org.tmt.aps.peas.config.model.GlobalConfig;
import org.tmt.aps.peas.config.model.ProcedureConfig;
import org.tmt.aps.peas.extInterface.business.AcsMgmt;
import org.tmt.aps.peas.extInterface.business.CameraMgmt;
import org.tmt.aps.peas.extInterface.business.DcsMgmt;
import org.tmt.aps.peas.extinf.CameraCommand;
import org.tmt.aps.peas.frame.business.FrameMgmt;
import org.tmt.aps.peas.frame.model.ProcedureCcdFrame;
import org.tmt.aps.peas.instrument.business.PhysicalModel;
import org.tmt.aps.peas.instrument.model.PupilMaskType;
import org.tmt.aps.peas.procedure.business.ProcedureExecutionMgmt;
import org.tmt.aps.peas.procedure.business.ProcedureExecutionState;
import org.tmt.aps.peas.procedure.model.CreateRefBeamMapProcedureOutput;
import org.tmt.aps.peas.procedure.model.FineScreenIterationOutput;
import org.tmt.aps.peas.procedure.model.FineScreenProcedureOutput;
import org.tmt.aps.peas.procedure.model.Procedure;
import org.tmt.aps.peas.procedure.model.ProcedureType;
import org.tmt.aps.peas.refBeamMap.business.CentroidMapMgmt;
import org.tmt.aps.peas.refBeamMap.model.RefBeamMap;
import org.tmt.aps.peas.session.model.Session;
import org.tmt.aps.peas.statusLog.business.StatusLogger;
import org.tmt.aps.peas.visualization.business.GraphicDisplayMgmt;
import org.tmt.aps.peas.visualization.business.UserPromptMgmt;

/**
 * Executor for the Fine Screen procedure
 * @author smichaels
 */
@Singleton
@Startup
public class FineScreenExecutor {

	Logger logger = Logger.getLogger(this.getClass());

	@EJB
	private CameraMgmt cameraMgmt;
	@EJB
	private AcsMgmt acsMgmt;
	@EJB
	private DcsMgmt dcsMgmt;
	@EJB
	private FrameMgmt frameMgmt;
	@EJB
	private GraphicDisplayMgmt graphicDisplayMgmt;
	@EJB
	private ReadyCameraSubflow readyCameraSubflow;
	@EJB
	private UserPromptMgmt userPromptMgmt;
	@EJB
	private StatusLogger statusLogger;
	@EJB
	private ProcedureExecutionMgmt procedureExecutionMgmt;
	@EJB
	private ProcedureExecutionState procedureExecutionState;
	@EJB
	private ComputationLibraryImpl computationLibrary;
	@EJB
	PhysicalModel physicalModel;
	@EJB
	private GetFrameCentroidsExecutor getFrameCentroidsExecutor;
	@EJB
	private CenterTelescopeSubflow centerTelescopeSubflow;
	@EJB
	private CentroidMapMgmt centroidMapMgmt;
	@EJB
	private ConstantsCache constantsCache;
	@EJB
	private SubimageDefCache subimageDefCache;
	@EJB
	private CreateRefMapExecutor createRefMapExecutor;
	@EJB
	private PupilRegistrationLoopSubflow pupilRegistrationLoopSubflow;

	
	private List<String> logMessages;

	public List<String> getLogMessages() {
		return logMessages;
	}

	public void setLogMessages(List<String> logMessages) {
		this.logMessages = logMessages;
	}

	@PostConstruct
	void init() {
		logger.debug("PassiveTiltExecutor::PostConstruct::");
	}

	@Asynchronous
	public Future<?> testMethod() {
		logger.debug("PassiveTiltExecutor::testMethod::");
		return null;
	}

	/**
	 * Executor method: this method is the Fine Screen flow
	 */
	@Asynchronous
	public void executeProcedure(Procedure procedure, Session currentSession) {

		logger.info("Fine Screen Executor::executeProcedure::");

		try {

			ProcedureConfig procedureConfig = procedure.getProcedureConfigSet().getProcedureConfig();
			GlobalConfig globalConfig = procedure.getProcedureConfigSet().getGlobalConfig();

			FineScreenProcedureOutput procedureOutput = (FineScreenProcedureOutput) procedure.getProcedureOutput();
			// V3.0 - save it in procedureExecutionState to avoid transient Procedure fields not persisting outside transactions
			procedureExecutionState.setCurrentProcedureOutput(procedureOutput);

			statusLogger.log("procedure.start", procedure.getProcedureType().getProcedureTypeName());

			RefBeamMap currentRefMap = centroidMapMgmt.getCurrentRefBeamMap(physicalModel.getInstrument().getInstrumentId(),
					procedureConfig.getPupilMask().getPupilMaskType().getPupilMaskTypeId(), procedureConfig.getFilter().getFilterType()
							.getFilterTypeId(), -1);

			
			
			if (procedureConfig.getFrameSource() == Constants.FRAME_SOURCE_CCD || currentRefMap == null) {

				boolean autoTakeRefMap = false;
				if (currentRefMap == null) {
					autoTakeRefMap = true;
				} else if (procedureConfig.getAutoTakeRefBeam() == Constants.AUTO_TAKE_REF_MAPS_NO) {
					autoTakeRefMap = false;
				} else {

					try {
						
						computationLibrary.autoRefMapCheck(procedure.getProcedureConfigSet().getAutoRefMapConfig(), globalConfig.getCoarseMirrorDefault(), 
								globalConfig.getFineMirrorDefault(), physicalModel.getInstrument().getCcd().getLeftTemperature(), 
								physicalModel.getInstrument().getCcd().getRightTemperature(),procedureConfig.getNumberOfTrials(), new Date(), currentRefMap);

					} catch (AutoRefMapCheckException e) {

						statusLogger.log(e.getKey(), e.getArg1(), e.getArg2());

						if (procedureConfig.getAutoTakeRefBeam() == Constants.AUTO_TAKE_REF_MAPS_PROMPT) {
							// prompt user
							autoTakeRefMap = userPromptMgmt.displayYesNoDialog("New Ref Map Needed", e.getText() + "\nTake new Ref Map?");

						} else {
							autoTakeRefMap = true;
						}
					}
				}

				if (autoTakeRefMap) {

					CreateRefBeamMapProcedureOutput po = new CreateRefBeamMapProcedureOutput();
					Procedure subProcedure = procedureExecutionMgmt.performProcedureSetup(
							ProcedureType.PROCEDURE_TYPE_ID_CREATE_REFERENCE_BEAM_MAP, currentSession, 
							procedure.getTestNumber(), procedure.isOperational(), po);

					procedureExecutionMgmt.performProcedureStartup(subProcedure, null);

					procedureExecutionState.setPendingSubProcedure(subProcedure);

					// execute the subprocedure
					createRefMapExecutor.executeSynchronousProcedure(subProcedure, currentSession);

					currentRefMap = centroidMapMgmt.getCurrentRefBeamMap(physicalModel.getInstrument().getInstrumentId(), procedureConfig
							.getPupilMask().getPupilMaskType().getPupilMaskTypeId(), procedureConfig.getFilter().getFilterType()
							.getFilterTypeId(), -1);

				}
			}

			procedureExecutionState.setCurrentRefMap(currentRefMap);
			
			procedureExecutionState.addUsedRefMap(currentRefMap);

			logger.debug("light source 1 = " + procedureConfig.getLightSource());
			
			logger.debug("calcM2M1Config = " + procedure.getProcedureConfigSet().getCalcM2M1Config());
						
			/**********************************************/
			/*                 Ready Camera               */
			/**********************************************/			
			readyCameraSubflow.execute(procedure);
						
			procedureExecutionState.setCurrentOutputTarget(procedureOutput);

			statusLogger.log("procedure.using_curr_frame");
			statusLogger.log("procedure.trials", procedureConfig.getNumberOfTrials());

			logger.debug("light source 2 = " + procedureConfig.getLightSource());

			
			/***********************************************/
			/*             Startup Computations            */
			/***********************************************/
			StartupComputationsResult startupComputationsResult = computationLibrary.startupComputations(
					procedureConfig.getPupilMask().getArcsecPerMeter(),
					physicalModel.getInstrument().getCcd().getCcdType().getPixelSize());

			
			int readyCameraTime = 10;
			int trialsTime = 70;
         
			for (int i=0; i<procedureConfig.getNumberOfTrials(); i++) {
				
				int trialTimeDelta = (trialsTime/procedureConfig.getNumberOfTrials())*i + readyCameraTime;
				procedureExecutionState.setPercentComplete(trialTimeDelta);
				
				statusLogger.log("procedure.iteration", procedure.getProcedureType().getProcedureTypeName(), i+1, procedureConfig.getNumberOfTrials());
				
				procedureExecutionState.incrementIteration();
	
				// setup the iteration output as the output target
				FineScreenIterationOutput pio = new FineScreenIterationOutput();
				procedureExecutionState.setCurrentOutputTarget(pio);
				procedureOutput.addIteration(pio);
	
				/**********************************************/
				/*        PupilRegistration Subflow           */
				/**********************************************/			
				pupilRegistrationLoopSubflow.pupilRegistrationLoop(procedure, currentSession);
				
				ProcedureCcdFrame procedureCcdFrame = frameMgmt.findLatestProcedureCcdFrame(procedure);

				FindCentroidsResult findCentroidsResult = procedureCcdFrame.getCentroidMap().getFindCentroidsResult();
				
	
				/*****************************************************/
				/*              calculateCentroidStats               */
				/*****************************************************/
	
				CentroidOffsetsResult centroidOffsetsResult= pio.getCentroidOffsetsResult();
				SubimageDefList subimageDefList = subimageDefCache.getSubimageDefList( procedureConfig.getPupilMask().getPupilMaskType().getPupilMaskTypeId());
				
				computationLibrary.calculateCentroidStats(centroidOffsetsResult.getCcdCentroidOffsets(), subimageDefList.getNspotTypes(), 
						subimageDefList.getMissingSpotFlags(), findCentroidsResult.getFindCentStatusList());
	
				/*****************************************************/
				/*              fineScreenScaleError                 */
				/*****************************************************/
				
				@SuppressWarnings("unused")
				List<FloatPoint> centerSpots = Arrays.asList(constantsCache.getPrimaryMirrorConstants().getCenterSpot());
				
				// spots that can be used (found without errors and should be used for analysis)
				@SuppressWarnings("unused")
				int[] good_spots = 	computationLibrary.goodCentroidsFound(subimageDefList.getMissingSpotFlags(), findCentroidsResult.getFindCentStatusList());
				
				
				pio.getProcedureIterationDecisionLog().setTelescopeMoved(false);
	
				/*****************************************************/
				/*             Display Centroid Offsets              */
				/*****************************************************/
				
				if (procedureConfig.isAutoDisplayCentroidOffsets()) {
					graphicDisplayMgmt.displayCentroidOffsets(pio);
				}
				
				CalcM2M1Config calcM2M1Config = procedure.getProcedureConfigSet().getCalcM2M1Config();
				CalcM2M1Result calcM2M1Result = null;
				
				if (calcM2M1Config.isCalcMethodRayTrace()) {
				
					/*****************************************************/
					/*           Calculate M2 M1 Ray Trace               */
					/*****************************************************/
							
					calcM2M1Result = computationLibrary.calculateM2M1RayTrace(findCentroidsResult, 
							centroidOffsetsResult, 
							subimageDefList.getUseForM2InteriorSpotFlags(),
							calcM2M1Config.getM2PistonUnitPertibation(), 
							calcM2M1Config.getM2TTUnitPertibation(),
							constantsCache.getPrimaryMirrorConstants().getFineScreenSpotCoords(), 
							subimageDefList.getNspotTypes(),
							constantsCache.getTelescopeConstants(), 
							startupComputationsResult.getArcsecPerPixel(),
							constantsCache.getTelescopeConstants().getM2TtCorrectionFactor(),
							procedureConfig.getPupilMaskType());
					
				} else {
					
					/*****************************************************/
					/*           Calculate M2 M1 Analytical              */
					/*****************************************************/

					calcM2M1Result = computationLibrary.calculateM2M1Analytical(findCentroidsResult, 
							centroidOffsetsResult, 
							subimageDefList.getUseForM2InteriorSpotFlags(),
							constantsCache.getPrimaryMirrorConstants().getFineScreenSpotCoords(), 
							subimageDefList.getNspotTypes(),
							constantsCache.getTelescopeConstants(), 
							startupComputationsResult.getArcsecPerPixel(),
							constantsCache.getTelescopeConstants().getM2TtCorrectionFactor(),
							constantsCache.getPrimaryMirrorConstants().getaHex(),
							calcM2M1Config.getAnalyticalCalcStartSeg(),
							calcM2M1Config.getAnalyticalCalcEndSeg(), 
							procedureConfig.getPupilMaskType());
					
				}
								
				// calc centroid stats for pseudo pt 
				
				SubimageDefList subimageDefListPt = subimageDefCache.getSubimageDefList(PupilMaskType.PUPIL_MASK_TYPE_ID_36);				
				computationLibrary.calculatePseudoCentroidStats(calcM2M1Result.getM1MeanOffsetsCorrectedForM2PixelsCcd(), subimageDefListPt.getNspotTypes());

	
				// Go from segment tip/tilt offsets to actuator deltas with pistons set to zero
				/*****************************************************/
				/*                  ttOffsetsToActs                  */
				/*****************************************************/
				
				List<FloatPoint> actPosList = Arrays.asList(constantsCache.getPrimaryMirrorConstants().getPrimaryActPos());
				// lpz = local piston zeroed on a segment
				// TODO: the result here should be a TtOffsetsToActsResult object
				float[][] lpzActDeltas = computationLibrary.ttOffsetsToActs(actPosList, startupComputationsResult.getArcsecPerPixel(),
						calcM2M1Result.getM1MeanOffsetsCorrectedForM2PixelsCartesian(), globalConfig.getMirrorList());
		
				// Decompose the calculated actuators into pure tip/tilt and pure piston.
				// This code is to ensure that the pistons are indeed zero prior to proceding.
				/*****************************************************/
				/*                  decomposeActs                    */
				/*****************************************************/
				
				DecomposeActsResult decomposeActResult = computationLibrary.decomposeActs(lpzActDeltas);
				
				/*****************************************************/
				/*                  optimalPistons                   */
				/*****************************************************/	
				
				computationLibrary.calcDesiredActCommands(constantsCache.getPrimaryMirrorConstants().getaMatrix(), 
						decomposeActResult.getTipTiltActs(), globalConfig.getMirrorListInt());			

			} // end of iteration loop
			
			
			procedureExecutionState.setPercentComplete(trialsTime + readyCameraTime);

			procedureExecutionState.setCurrentOutputTarget(procedureOutput);

			
			/****************************************************/
			/*             calc average good spots              */
			/****************************************************/
			
			// this needs to be an average over all frames
			int[][] findCentStatusIterations = procedureOutput.getIterationValuesFor("FindCentroidsResult", "FindCentStatusList", int[].class).toArray(new int[0][0]);
			
			int[] goodSpots = computationLibrary.calculateAvgFindCentStatus(findCentStatusIterations);

			/*****************************************************/
			/*             calcAvgCentroidOffsets                */
			/*****************************************************/

			// we can average the centroid offsets, but cannot average the status list
			CentroidOffsetsResult[] offsetsIterations = procedureOutput.getIterationResultObjectFor("CentroidOffsetsResult", CentroidOffsetsResult.class).toArray(new CentroidOffsetsResult[0]);
			computationLibrary.calcAvgCentroidOffsets(offsetsIterations, goodSpots);
			
			/*****************************************************/
			/*              calculateCentroidStats - avg FS      */
			/*****************************************************/

			CentroidOffsetsResult avgCentroidOffsetsResult= procedureOutput.getCentroidOffsetsResult();
			
			SubimageDefList subimageDefList = subimageDefCache.getSubimageDefList( procedureConfig.getPupilMask().getPupilMaskType().getPupilMaskTypeId());
			
			computationLibrary.calculateAvgCentroidStats(avgCentroidOffsetsResult.getCcdCentroidOffsets(), subimageDefList.getNspotTypes(), 
					subimageDefList.getMissingSpotFlags(), goodSpots);

			/*****************************************************/
			/*              fineScreenScaleError - Avg           */
			/*****************************************************/
			
			@SuppressWarnings("unused")
			List<FloatPoint> centerSpots = Arrays.asList(constantsCache.getPrimaryMirrorConstants().getCenterSpot());
						
			
			/*****************************************************/
			/*          Display Avg FS Centroid Offsets          */
			/*****************************************************/
			
			// Display the average centroid offsets 
			if (procedureConfig.isAutoDisplayAvgFsCentroidOffsets()) {
			
				graphicDisplayMgmt.displayAvgFsCentroidOffsets(procedureOutput);
			}

			procedureExecutionState.setPercentComplete(85);

			
			// Calc mean and eom for M2 Piston/Tip/Tilt Error over all iterations
			
			Float[] m2PistonErrors = procedureOutput.getIterationValuesFor("CalcM2M1Result", "M2Piston", Float.class).toArray(new Float[0]);
			FloatPoint[] m2TipTiltErrors = procedureOutput.getIterationValuesFor("CalcM2M1Result", "M2TipTiltTelescopeCoords", FloatPoint.class).toArray(new FloatPoint[0]);
						
			CalcM2PttErrorsMeanEomResult calcM2PttErrorsMeanEomResult = computationLibrary.calcM2PttErrorsMeanEom(m2PistonErrors, m2TipTiltErrors);
			
			// output mean and eom of ptt
			statusLogger.log("calc.m2pttmeaneom", 
					-calcM2PttErrorsMeanEomResult.getMeanM2PistonErrorUm(), calcM2PttErrorsMeanEomResult.getEomM2PistonErrorUm(), 
					-calcM2PttErrorsMeanEomResult.getMeanM2TipTiltErrorArcsec().x, calcM2PttErrorsMeanEomResult.getEomM2TipTiltErrorArcsec().x, 
					-calcM2PttErrorsMeanEomResult.getMeanM2TipTiltErrorArcsec().y, calcM2PttErrorsMeanEomResult.getEomM2TipTiltErrorArcsec().y); 

			/*****************************************************/
			/*             Calculate M2Actuators                 */
			/*****************************************************/

			CalcM2ActuatorsFromPttResult m2ActResult = computationLibrary.calcM2ActuatorsFromPtt(calcM2PttErrorsMeanEomResult.getMeanM2PistonError(), calcM2PttErrorsMeanEomResult.getMeanM2TipTiltError(), constantsCache.getTelescopeConstants().getM2ActuatorRadius());			

			statusLogger.log("calc.m2actuators", m2ActResult.getDeltaSecondardyActCmds()[0], m2ActResult.getDeltaSecondardyActCmds()[1], m2ActResult.getDeltaSecondardyActCmds()[2]);


			// prepare to command secondary
			boolean sendM2Command = procedureConfig.getAutoCommandSecondary() == Constants.AUTO_SEND_ACT_DELTAS_YES;
			if (procedureConfig.getAutoCommandSecondary() == Constants.AUTO_SEND_M2_ACT_DELTAS_PROMPT) {
				
				// Display to user and ask if they want to command
				String m2pttMeanEomText = MessageGenerator.generateMessage("calc.m2pttmeaneom.html", 
						-calcM2PttErrorsMeanEomResult.getMeanM2PistonErrorUm(), calcM2PttErrorsMeanEomResult.getEomM2PistonErrorUm(), 
						-calcM2PttErrorsMeanEomResult.getMeanM2TipTiltErrorArcsec().x, calcM2PttErrorsMeanEomResult.getEomM2TipTiltErrorArcsec().x, 
						-calcM2PttErrorsMeanEomResult.getMeanM2TipTiltErrorArcsec().y, calcM2PttErrorsMeanEomResult.getEomM2TipTiltErrorArcsec().y); 
				
				String m2ActDeltaText = MessageGenerator.generateMessage("calc.m2actuators.html",m2ActResult.getDeltaSecondardyActCmds()[0], m2ActResult.getDeltaSecondardyActCmds()[1], m2ActResult.getDeltaSecondardyActCmds()[2]);
				
				sendM2Command = userPromptMgmt.displayYesNoDialog("Secondary Mirror Command", m2pttMeanEomText + "\n\n" + m2ActDeltaText + "\n\n\nCommand Secondary Mirror?");
			}

			procedureExecutionState.setPercentComplete(90);

			/*****************************************************/
			/*                   Command M2                      */
			/*****************************************************/
			
			boolean dcsCommandsSent = false;
			if (sendM2Command) {
	
				try {
					
					statusLogger.log("fs.m2_act_cmd_started");
					// send out the commands
					dcsMgmt.commandSecondaryDeltasInUm(m2ActResult.getDeltaSecondardyActCmds());
	
					statusLogger.log("fs.m2_act_cmd_success");
					logger.info("commandSecondaryDeltasInUm: success");
					dcsCommandsSent = true;
										
				} catch (Exception e) {
					statusLogger.log("fs.m2_act_cmd_failed");
					logger.error(MessageGenerator.generateMessage("command.error"), e);
				}
	
			}
			
			procedureOutput.getProcedureDecisionLog().setM2CmdsSent(dcsCommandsSent);

			// query focus and tilts and store in procedure output
			// FIXME - this is unorthodox.  there should be a general pile of state information around the telescope, 
			// as it is implemented, it is with computation outputs.  It is not handled automatically.  Also, in
			// order for reports to work, M2FocusAndTilts must be in the computation.model package.  This doesn't
			// really fir because it is not a computation output.
			try {
				double[] m2FocusAndTilts = dcsMgmt.queryM2FocusAndTilts();
				((FineScreenProcedureOutput)procedureOutput).setM2FocusAndTilts(new M2FocusAndTilts(m2FocusAndTilts));
				statusLogger.log("fs.m2_focus_tilt", m2FocusAndTilts[0], m2FocusAndTilts[1], m2FocusAndTilts[2]);
			} catch (Exception e) {
					
				statusLogger.log("fs.m2_focus_tilt_query_failed");
				logger.error(MessageGenerator.generateMessage("command.failure"), e);
					
			}	
			
			
			/*****************************************************/
			/*      Calculate Average Seg Tip/Tilts              */
			/*****************************************************/
			FloatPoint[][] m1SegmentTipTiltErrorsCcd = procedureOutput.getIterationValuesFor("CalcM2M1Result", "M1MeanOffsetsCorrectedForM2PixelsCcd", FloatPoint[].class).toArray(new FloatPoint[0][0]);
			FloatPoint[][] m1SegmentTipTiltErrorsCartesian = procedureOutput.getIterationValuesFor("CalcM2M1Result", "M1MeanOffsetsCorrectedForM2PixelsCartesian", FloatPoint[].class).toArray(new FloatPoint[0][0]);
			// this value will get overwritten in FineScreenProcedureOutput
			CalcSegmentMeanTipTiltsResult calcSegmentMeanTipTiltsResultCcd = computationLibrary.calcSegmentMeanTipTilts(m1SegmentTipTiltErrorsCcd);
			// this will overwrite CalcSegmentMeanTipTiltsResult in FineScreenProcedureOutput
			CalcSegmentMeanTipTiltsResult calcSegmentMeanTipTiltsResultCartesian = computationLibrary.calcSegmentMeanTipTilts(m1SegmentTipTiltErrorsCartesian);
			
			// calc centroid stats for pseudo pt 
			
			SubimageDefList subimageDefListPt = subimageDefCache.getSubimageDefList(PupilMaskType.PUPIL_MASK_TYPE_ID_36);				
			computationLibrary.calculatePseudoCentroidStats(calcSegmentMeanTipTiltsResultCcd.getSegmentMeanTipTiltErrors(), subimageDefListPt.getNspotTypes());

			
			// Display the average centroid offsets 
			if (procedureConfig.isAutoDisplayAvgPtCentroidOffsets()) {
				
				// average centroid offsets is a different display from centroid offsets and requires different inputs
				// PSEUDO passive tilt.  The display itself will have different text, inputs, etc.
				graphicDisplayMgmt.displayAvgPtCentroidOffsets(procedureOutput);
			}

			procedureExecutionState.setPercentComplete(95);

			
			// Go from segment tip/tilt offsets to actuator deltas with pistons set to zero
			/*****************************************************/
			/*                  ttOffsetsToActs                  */
			/*****************************************************/
			
			List<FloatPoint> actPosList = Arrays.asList(constantsCache.getPrimaryMirrorConstants().getPrimaryActPos());
			// lpz = local piston zeroed on a segment
			// TODO: the result here should be a TtOffsetsToActsResult object
			float[][] lpzActDeltas = computationLibrary.ttOffsetsToActs(actPosList, startupComputationsResult.getArcsecPerPixel(),
					calcSegmentMeanTipTiltsResultCartesian.getSegmentMeanTipTiltErrors(), globalConfig.getMirrorList());
	
			// Decompose the calculated actuators into pure tip/tilt and pure piston.
			// This code is to ensure that the pistons are indeed zero prior to proceding.
			/*****************************************************/
			/*                  decomposeActs                    */
			/*****************************************************/
			
			DecomposeActsResult decomposeActResult = computationLibrary.decomposeActs(lpzActDeltas);
			
			/*****************************************************/
			/*                  optimalPistons                   */
			/*****************************************************/
			
			computationLibrary.calcDesiredActCommands(constantsCache.getPrimaryMirrorConstants().getaMatrix(), 
					decomposeActResult.getTipTiltActs(), globalConfig.getMirrorListInt());			

			
			// display the pistonDeltas
			if (procedureConfig.isAutoDisplayActuatorDeltas()) {
				graphicDisplayMgmt.displayActuatorDeltas(procedureOutput);
			}
			
			// calculate std of iteration desired act delta rms. focus mode and non-focus mode rms
			Float[] desiredActDeltaRmsIterations = procedureOutput.getIterationValuesFor("CalcDesiredActCommandsResult", "DesiredActDeltasRms", Float.class).toArray(new Float[0]);
			Float[] desiredActDeltaFmRmsIterations = procedureOutput.getIterationValuesFor("CalcDesiredActCommandsResult", "DesiredActDeltasFmRms", Float.class).toArray(new Float[0]);
			Float[] desiredActDeltaNoFmRmsIterations = procedureOutput.getIterationValuesFor("CalcDesiredActCommandsResult", "DesiredActDeltasNoFmRms", Float.class).toArray(new Float[0]);
			
			
			// add focus mode, and non-focus mode values to this
			CalcDesiredActDeltasRmsEomResult calcDesiredActDeltasRmsEomResult = computationLibrary.calcDesiredActDeltasRmsEom(desiredActDeltaRmsIterations, desiredActDeltaFmRmsIterations, desiredActDeltaNoFmRmsIterations);
			
			
			statusLogger.log("calc.desiredm1cmds", 
					procedureOutput.getCalcDesiredActCommandsResult().getDesiredActDeltasRms(), 
					calcDesiredActDeltasRmsEomResult.getDesiredActDeltasRmsEom(),
					procedureOutput.getCalcDesiredActCommandsResult().getDesiredActDeltasNoFmRms(),
					calcDesiredActDeltasRmsEomResult.getDesiredActDeltasNoFmRmsEom(),
					procedureOutput.getCalcDesiredActCommandsResult().getDesiredActDeltasFmRms(),
					calcDesiredActDeltasRmsEomResult.getDesiredActDeltasFmRmsEom());

			procedureExecutionState.setPercentComplete(98);

			
			// prepare to command primary
			boolean sendM1Command = procedureConfig.getAutoSendActuatorCmds() == Constants.AUTO_SEND_ACT_DELTAS_YES;
			if (procedureConfig.getAutoSendActuatorCmds() == Constants.AUTO_SEND_ACT_DELTAS_PROMPT) {
				
				// Display to user and ask if they want to command				
				String actDeltaRmsText = MessageGenerator.generateMessage("calc.desiredm1cmds.html",
						procedureOutput.getCalcDesiredActCommandsResult().getDesiredActDeltasRms(), 
						calcDesiredActDeltasRmsEomResult.getDesiredActDeltasRmsEom(),
						procedureOutput.getCalcDesiredActCommandsResult().getDesiredActDeltasNoFmRms(),
						calcDesiredActDeltasRmsEomResult.getDesiredActDeltasNoFmRmsEom(),
						procedureOutput.getCalcDesiredActCommandsResult().getDesiredActDeltasFmRms(),
						calcDesiredActDeltasRmsEomResult.getDesiredActDeltasFmRmsEom());
				
				sendM1Command = userPromptMgmt.displayYesNoDialog("Primary Mirror Command", actDeltaRmsText  + "\n\n\nCommand Primary Mirror?");
			}

	
			// command ACS
			boolean commandsSent = false;
			if (sendM1Command) {
	
				statusLogger.log("pt.m1_act_cmd_started");
				// send out the commands
				procedureExecutionMgmt.commandActuatorDeltas(procedureOutput.getCalcDesiredActCommandsResult().getDesiredActDeltas());

				statusLogger.log("pt.m1_act_cmd_success");
				logger.info("doSendActDeltaCommands: success");
				commandsSent = true;
					
				try {
					// take and store a snapshot
					int snapNum = acsMgmt.commandTakeSnap();
					procedureOutput.getProcedureDecisionLog().setM1SnapNumberAfter(snapNum);
					
				} catch (Exception e) {
					statusLogger.log("pt.m1_act_cmd_failed");
					logger.error(MessageGenerator.generateMessage("command.error"), e);
				}
	
			}
					
			procedureOutput.getProcedureDecisionLog().setM1CmdsSent(commandsSent);
		
			
			if (procedureConfig.getLightSource() == ProcedureConfig.LIGHT_SOURCE_LED) {
				// turn off reference beams - need to wait for response				
				Future<Integer> refBeamFuture = cameraMgmt.commandReferenceBeamState(CameraCommand.OFF);
				procedureExecutionState.setPercentComplete(99);
				long waitPeriodMs = Utils.waitForComplete(refBeamFuture);
	        	statusLogger.log("camera.cmd.complete", waitPeriodMs/1000.0);
			}
			
			// close shutter
			// FIXME: remove this call when all shutter usage is deprecated
			//cameraMgmt.commandCcdShutterState(CameraCommand.CLOSED);
	
			statusLogger.log("procedure.success", procedure.getProcedureType().getProcedureTypeName());
	
			procedureExecutionState.setPercentComplete(100);
				
		} catch (Throwable e) {
			procedureExecutionMgmt.handleProcedureException(procedure, e);
		}


		statusLogger.log("procedure.saving");

		procedureExecutionMgmt.performProcedureCompletion(procedure, currentSession);
	}

}
